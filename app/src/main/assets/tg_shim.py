import sys, types, re as _re, inspect as _insp

def _mod(name, **kw):
    m = types.ModuleType(name); m.__dict__.update(kw); sys.modules[name] = m; return m

class _Obj:
    def __init__(s, **kw): s.__dict__.update(kw)
    def __repr__(s): return type(s).__name__ + repr(s.__dict__)

class User(_Obj):
    full_name = property(lambda s: s.first_name)
class Chat(_Obj): pass
class TelegramForbiddenError(Exception): pass
class InlineKeyboardButton(_Obj):
    def __init__(s, text, callback_data=None, url=None): _Obj.__init__(s, text=text, callback_data=callback_data, url=url)
class InlineKeyboardMarkup(_Obj):
    def __init__(s, inline_keyboard): _Obj.__init__(s, inline_keyboard=inline_keyboard)
class KeyboardButton(_Obj):
    def __init__(s, text): _Obj.__init__(s, text=text)
class ReplyKeyboardMarkup(_Obj):
    def __init__(s, keyboard, resize_keyboard=False): _Obj.__init__(s, keyboard=keyboard, resize_keyboard=resize_keyboard)

class PhotoSize(_Obj):
    def __init__(s, file_id, **kw): _Obj.__init__(s, file_id=file_id, **kw)
class Document(_Obj):
    def __init__(s, file_id, file_name=None, **kw): _Obj.__init__(s, file_id=file_id, file_name=file_name, **kw)
class LabeledPrice(_Obj):
    def __init__(s, label, amount): _Obj.__init__(s, label=label, amount=amount)
class SuccessfulPayment(_Obj):
    def __init__(s, total_amount, currency, invoice_payload, telegram_payment_charge_id="x"):
        _Obj.__init__(s, total_amount=total_amount, currency=currency, invoice_payload=invoice_payload, telegram_payment_charge_id=telegram_payment_charge_id)
class State:
    def __init__(s, name=None): s.name = name
    state = property(lambda s: s.name)
    def __call__(s, ev): return getattr(ev, "_st", None) == s.name
class _SGMeta(type):
    def __init__(c, n, b, d):
        type.__init__(c, n, b, d)
        for k, v in d.items():
            if isinstance(v, State): v.name = n + ":" + k
class StatesGroup(metaclass=_SGMeta): pass
class FSMContext:
    def __init__(s, store, key): s._s = store; s._k = key
    def _r(s): return s._s.setdefault(s._k, {"st": None, "data": {}})
    async def set_state(s, st): s._r()["st"] = st.name if isinstance(st, State) else st
    async def get_state(s): return s._s.get(s._k, {}).get("st")
    async def update_data(s, **kw): s._r()["data"].update(kw)
    async def get_data(s): return dict(s._s.get(s._k, {}).get("data", {}))
    async def clear(s): s._s.pop(s._k, None)

class Message(_Obj):
    async def answer_photo(s, photo, caption=None): return await s.bot.send_photo(s.chat.id, photo, caption=caption)
    async def answer_document(s, document, caption=None): return await s.bot.send_document(s.chat.id, document, caption=caption)
    async def answer(s, text, reply_markup=None, parse_mode=None):
        return await s.bot.send_message(s.chat.id, text, reply_markup=reply_markup, parse_mode=parse_mode)
    async def reply(s, text, **kw): return await s.answer(text, **kw)
class CallbackQuery(_Obj):
    async def answer(s, text=None, show_alert=False): s.bot.alerts.append(text)

class Bot:
    def __init__(s, token, **kw):
        if not _re.fullmatch(r"\d+:[\w-]{3,}", str(token)): raise ValueError("Token is invalid!")
        s.token = token; s.outbox = []; s.alerts = []; s.blocked = set()
    async def send_message(s, chat_id, text, reply_markup=None, parse_mode=None):
        if chat_id in s.blocked: raise TelegramForbiddenError("Forbidden: bot was blocked by the user")
        m = {"chat_id": chat_id, "text": text}
        if reply_markup is not None: m["reply_markup"] = reply_markup
        if parse_mode: m["parse_mode"] = parse_mode
        s.outbox.append(m); return m
    async def send_photo(s, chat_id, photo, caption=None):
        m = {"chat_id": chat_id, "photo": photo, "caption": caption}; s.outbox.append(m); return m
    async def send_document(s, chat_id, document, caption=None):
        m = {"chat_id": chat_id, "document": document, "caption": caption}; s.outbox.append(m); return m
    async def send_invoice(s, chat_id, title, description, payload, currency, prices, provider_token=None):
        m = {"chat_id": chat_id, "invoice": {"title": title, "payload": payload, "currency": currency, "total": sum(p.amount for p in prices)}}
        s.outbox.append(m); return m
    def texts(s): return [m["text"] for m in s.outbox if "text" in m]   # помощник тренажёра, в aiogram его нет

class CommandObject(_Obj): pass
class Command:
    def __init__(s, *cmds): s.cmds = [str(c).lstrip("/").lower() for c in cmds]
    def __call__(s, ev):
        t = getattr(ev, "text", None)
        if not t or not t.startswith("/"): return False
        head, _, args = t.partition(" ")
        name = head[1:].split("@")[0].lower()
        return {"command": CommandObject(command=name, args=args.strip() or None)} if name in s.cmds else False
def CommandStart(): return Command("start")

class _MF:
    def __init__(s, ops=()): s._ops = ops
    def __getattr__(s, n):
        if n.startswith("__"): raise AttributeError(n)
        return _MF(s._ops + (("a", n),))
    def __call__(s, *a, **k): return _MF(s._ops + (("c", a, k),))
    def __eq__(s, o): return _MF(s._ops + (("o", lambda v: v == o),))
    def __ne__(s, o): return _MF(s._ops + (("o", lambda v: v != o),))
    __hash__ = None
    def in_(s, vals): return _MF(s._ops + (("o", lambda v: v in vals),))
    def __invert__(s): return _Not(s)
    def __and__(s, o): return _Both(s, o, all)
    def __or__(s, o): return _Both(s, o, any)
    def _run(s, ev):
        v = ev
        for op in s._ops:
            if op[0] == "a": v = getattr(v, op[1], None)
            elif op[0] == "c":
                if v is None: return None
                v = v(*op[1], **op[2])
            else: v = op[1](v)
        return v
class _Not(_MF):
    def __init__(s, f): s.f = f
    def _run(s, ev): return not s.f._run(ev)
class _Both(_MF):
    def __init__(s, a, b, fn): s.a = a; s.b = b; s.fn = fn
    def _run(s, ev): return s.fn([bool(s.a._run(ev)), bool(s.b._run(ev))])
F = _MF()

def _check(f, ev):
    if hasattr(f, "_run"): return bool(f._run(ev)), {}
    r = f(ev)
    return (True, r) if isinstance(r, dict) else (bool(r), {})

class Router:
    def __init__(s, name=None): s._h = {"message": [], "callback_query": []}; s._sub = []
    def _reg(s, kind, flt):
        def deco(fn): s._h[kind].append((flt, fn)); return fn
        return deco
    def message(s, *f): return s._reg("message", f)
    def callback_query(s, *f): return s._reg("callback_query", f)
    def include_router(s, r): s._sub.append(r)
    async def _dispatch(s, kind, ev, data):
        for flt, fn in s._h[kind]:
            extra = {}; ok = True
            for x in flt:
                good, e = _check(x, ev)
                if not good: ok = False; break
                extra.update(e)
            if ok:
                kw = dict(data); kw.update(extra)
                ps = _insp.signature(fn).parameters
                if not any(p.kind == p.VAR_KEYWORD for p in ps.values()): kw = {k: v for k, v in kw.items() if k in ps}
                return True, await fn(ev, **kw)
        for r in s._sub:
            ok, res = await r._dispatch(kind, ev, data)
            if ok: return ok, res
        return False, None

class Dispatcher(Router):
    def __init__(s, storage=None): Router.__init__(s); s._fsm = {}
    def _user(s, name, uid): return User(id=uid, first_name=name, username=name.lower(), is_bot=False)
    async def _go(s, kind, ev, bot):
        key = ev.chat.id if kind == "message" else ev.message.chat.id
        ev.__dict__["_st"] = s._fsm.get(key, {}).get("st")
        return (await s._dispatch(kind, ev, {"bot": bot, "state": FSMContext(s._fsm, key)}))[0]
    async def feed_message(s, bot, text=None, chat_id=1, name="Аня", **extra):
        m = Message(message_id=len(bot.outbox) + 1, text=text, chat=Chat(id=chat_id, type="private"), from_user=s._user(name, chat_id), bot=bot, **extra)
        return await s._go("message", m, bot)
    async def feed_text(s, bot, text, chat_id=1, name="Аня"): return await s.feed_message(bot, text, chat_id, name)
    async def feed_callback(s, bot, data, chat_id=1, name="Аня"):
        m = Message(text="", chat=Chat(id=chat_id, type="private"), bot=bot)
        c = CallbackQuery(id="1", data=data, from_user=s._user(name, chat_id), message=m, bot=bot)
        return await s._go("callback_query", c, bot)
    async def feed_update(s, bot, upd):
        if "message" in upd:
            m = upd["message"]; u = m.get("from") or {"id": m["chat"]["id"]}
            return await s.feed_message(bot, m.get("text"), m["chat"]["id"], u.get("first_name", "?"))
        if "callback_query" in upd:
            c = upd["callback_query"]; return await s.feed_callback(bot, c["data"], chat_id=c["from"]["id"])
        return False
    async def start_polling(s, bot): print("polling: в тренажёре нет сети, используй dp.feed_text")

_t = _mod("aiogram.types", Message=Message, CallbackQuery=CallbackQuery, User=User, Chat=Chat, InlineKeyboardButton=InlineKeyboardButton,
          InlineKeyboardMarkup=InlineKeyboardMarkup, PhotoSize=PhotoSize, Document=Document, LabeledPrice=LabeledPrice, SuccessfulPayment=SuccessfulPayment, KeyboardButton=KeyboardButton, ReplyKeyboardMarkup=ReplyKeyboardMarkup)
_f = _mod("aiogram.filters", Command=Command, CommandObject=CommandObject, CommandStart=CommandStart)
_fs = _mod("aiogram.fsm.state", State=State, StatesGroup=StatesGroup)
_fc = _mod("aiogram.fsm.context", FSMContext=FSMContext)
_fm = _mod("aiogram.fsm", state=_fs, context=_fc)
_mod("aiogram.exceptions", TelegramForbiddenError=TelegramForbiddenError)
_mod("aiogram", Bot=Bot, Dispatcher=Dispatcher, Router=Router, F=F, types=_t, filters=_f, fsm=_fm)
