-- yuneko native: патч для Supabase. Запусти один раз: SQL Editor -> New query -> вставить -> Run.
-- Меняются только эти четыре функции, всё остальное остаётся как в supabase-all.sql:
--  1) искры, заработанные в нативном приложении (profile = native), идут в очки сезона наравне с веб-версией;
--  2) в сводке для друзей поле spark проверяется по лучшему из профилей main и native;
--  3) подарки и награды сезона не считаются очками сезона для того профиля, которым игрок пользовался последним;
--  4) покупка премиума за искры списывает с того профиля (main или native), где больше искр.
-- Если играть и в веб-версии, и в нативной, очки сезона суммируются из обоих профилей.

create or replace function public.vitok_data_guard() returns trigger
language plpgsql security definer set search_path = public as $$
declare
  rate      constant numeric := 0.025;  -- искр в секунду (около 2160 в сутки, честный максимум с премиумом и ускорителем заметно ниже)
  cap       constant numeric := 4000;   -- максимум накопленного запаса (хватает на достижения и подарки)
  first_cap constant numeric := 4000;   -- сколько можно загрузить при самой первой синхронизации (прогресс, набранный без аккаунта)
  g public.vitok_guard%rowtype;
  od jsonb;
  ne numeric; ns numeric; inc numeric; allowed numeric; cut numeric := 0;
  first boolean := false; sk numeric;
begin
  if coalesce(auth.role(), '') in ('', 'service_role') then
    return new;
  end if;
  if new.data is null or jsonb_typeof(new.data) <> 'object' then
    raise exception 'bad_data';
  end if;

  ne := greatest(case when jsonb_typeof(new.data->'earned') = 'number' then floor((new.data->>'earned')::numeric) else 0 end, 0);
  ns := greatest(case when jsonb_typeof(new.data->'spent')  = 'number' then floor((new.data->>'spent')::numeric)  else 0 end, 0);

  select * into g from public.vitok_guard where user_id = new.user_id and profile = new.profile for update;
  if not found then
    -- Старый пользователь (данные уже в облаке): за основу берём то, что там лежит. Новый: стартуем с нуля.
    select data into od from public.vitok_data where user_id = new.user_id and profile = new.profile;
    g.user_id := new.user_id; g.profile := new.profile;
    g.clamped := 0; g.last_clamp := null; g.updated_at := now();
    if od is not null then
      g.earned := greatest(case when jsonb_typeof(od->'earned') = 'number' then floor((od->>'earned')::numeric) else 0 end, 0);
      g.spent  := greatest(case when jsonb_typeof(od->'spent')  = 'number' then floor((od->>'spent')::numeric)  else 0 end, 0);
      g.budget := cap;
    else
      g.earned := 0; g.spent := 0; g.budget := first_cap;
      first := true;  -- самая первая загрузка не считается в очки сезона
    end if;
    g.season_skip := 0;
    insert into public.vitok_guard(user_id, profile, earned, spent, budget, clamped, last_clamp, updated_at)
      values (g.user_id, g.profile, g.earned, g.spent, g.budget, 0, null, g.updated_at)
      on conflict (user_id, profile) do nothing;
  end if;

  g.budget := least(cap, g.budget + greatest(0, extract(epoch from (now() - g.updated_at))) * rate);

  inc := ne - g.earned;
  if inc > 0 then
    allowed := floor(g.budget);
    if inc > allowed then cut := inc - allowed; inc := allowed; end if;
    g.budget := g.budget - inc;
  elsif inc < 0 then
    -- откат (человек снял отметку): запас возвращается, итог не меняется
    g.budget := least(cap, g.budget - inc);
  end if;
  g.earned := g.earned + inc;

  -- очки сезона = заработанные за месяц искры, уже прошедшие проверку выше (подарки не считаются)
  if inc <> 0 and not first and new.profile in ('main', 'native') then
    sk := least(g.season_skip, greatest(inc, 0));
    g.season_skip := g.season_skip - sk;
    insert into public.season_scores(season, user_id, score)
      values (public.season_key(), new.user_id, greatest(inc - sk, 0))
      on conflict (season, user_id) do update
        set score = greatest(0, public.season_scores.score + (inc - sk));
  end if;

  -- потрачено: только вверх и не больше заработанного
  ns := greatest(g.spent, least(greatest(ns, g.spent), g.earned));
  g.spent := ns;

  new.data := jsonb_set(jsonb_set(new.data, '{earned}', to_jsonb(g.earned)), '{spent}', to_jsonb(g.spent));

  update public.vitok_guard
     set earned = g.earned, spent = g.spent, budget = g.budget, season_skip = g.season_skip,
         clamped = clamped + cut,
         last_clamp = case when cut > 0 then now() else last_clamp end,
         updated_at = now()
   where user_id = new.user_id and profile = new.profile;
  return new;
end
$$;

create or replace function public.profiles_stats_guard() returns trigger
language plpgsql security definer set search_path = public as $$
declare
  bal numeric; sp numeric; st numeric; allow numeric; arr jsonb;
begin
  if coalesce(auth.role(), '') in ('', 'service_role') then
    return new;
  end if;
  if new.stats is null then
    return new;
  end if;
  if jsonb_typeof(new.stats) <> 'object' or length(new.stats::text) > 6000 then
    new.stats := null;
    return new;
  end if;

  if new.stats ? 'spark' then
    select max(g.earned - g.spent) into bal from public.vitok_guard g where g.user_id = new.user_id and g.profile in ('main', 'native');
    bal := greatest(coalesce(bal, 0), 0);
    sp := case when jsonb_typeof(new.stats->'spark') = 'number' then (new.stats->>'spark')::numeric else 0 end;
    new.stats := jsonb_set(new.stats, '{spark}', to_jsonb(least(greatest(sp, 0), bal)));
  end if;

  if new.stats ? 'streak' then
    st := case when jsonb_typeof(new.stats->'streak') = 'number' then (new.stats->>'streak')::numeric else 0 end;
    if tg_op = 'UPDATE' and old.stats is not null
       and jsonb_typeof(old.stats->'sts') = 'number' and jsonb_typeof(old.stats->'streak') = 'number' then
      allow := (old.stats->>'streak')::numeric + floor((extract(epoch from now()) - (old.stats->>'sts')::numeric) / 86400) + 1;
    else
      allow := 365;  -- первая публикация: серию, набранную без аккаунта, не проверить
    end if;
    new.stats := jsonb_set(new.stats, '{streak}', to_jsonb(greatest(0, least(st, allow))));
  end if;

  if jsonb_typeof(new.stats->'wk') = 'array' then
    select coalesce(jsonb_agg(
             least(greatest(case when jsonb_typeof(t.e) = 'number' then (t.e #>> '{}')::numeric else 0 end, 0), 1440)
             order by t.o), '[]'::jsonb)
      into arr
      from jsonb_array_elements(new.stats->'wk') with ordinality as t(e, o)
     where t.o <= 7;
    new.stats := jsonb_set(new.stats, '{wk}', arr);
  end if;

  new.stats := new.stats || jsonb_build_object('sts', extract(epoch from now()));
  return new;
end
$$;

create or replace function public.claim_gifts() returns int
language plpgsql security definer set search_path = public as $$
declare s int;
begin
  if auth.uid() is null then return 0; end if;
  with c as (update public.gifts set claimed = true where user_id = auth.uid() and not claimed returning amount)
  select coalesce(sum(amount),0) into s from c;
  -- подарки и награды сезона не должны давать очки в рейтинге сезона
  if s > 0 then
    update public.vitok_guard set season_skip = season_skip + s where user_id = auth.uid() and profile = (select g2.profile from public.vitok_guard g2 where g2.user_id = auth.uid() and g2.profile in ('main', 'native') order by g2.updated_at desc limit 1);
  end if;
  return s;
end $$;

revoke all on function public.claim_gifts() from public, anon;
grant execute on function public.claim_gifts() to authenticated;

create or replace function public.buy_premium_sparks() returns timestamptz
language plpgsql security definer set search_path = public as $$
declare
  price int := 10000;
  g public.vitok_guard%rowtype;
  r timestamptz;
begin
  if auth.uid() is null then raise exception 'auth'; end if;
  select * into g from public.vitok_guard where user_id = auth.uid() and profile in ('main', 'native') order by (earned - spent) desc limit 1 for update;
  if not found or g.earned - g.spent < price then raise exception 'not_enough'; end if;
  if (select premium_until from public.profiles where user_id = auth.uid()) > now() + interval '335 days' then
    raise exception 'too_far';
  end if;
  perform set_config('vitok.bypass', '1', true);
  update public.profiles
     set premium_until = greatest(coalesce(premium_until, now()), now()) + interval '30 days'
   where user_id = auth.uid()
   returning premium_until into r;
  if not found then raise exception 'no_profile'; end if;
  -- списание: триггер vitok_data_guard примет рост spent (баланс уже проверен выше)
  update public.vitok_data
     set data = jsonb_set(data, '{spent}', to_jsonb(g.spent + price))
   where user_id = auth.uid() and profile = g.profile;
  return r;
end $$;

revoke all on function public.buy_premium_sparks() from public, anon;
grant execute on function public.buy_premium_sparks() to authenticated;
