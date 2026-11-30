import sys, types, json as _json, re as _re

def _mod(name, **kw):
    m = types.ModuleType(name); m.__dict__.update(kw); sys.modules[name] = m; return m

# ---------------- мини-шаблонизатор (Jinja / Django) ----------------
class _AD:
    def __init__(s, d): s.__dict__['_d'] = d
    def __getattr__(s, k):
        d = s.__dict__['_d']
        if k in d: return _wrap(d[k])
        raise AttributeError(k)
    def __getitem__(s, k): return _wrap(s.__dict__['_d'][k])
    def __iter__(s): return iter(s.__dict__['_d'])
    def __str__(s): return str(s.__dict__['_d'])
    def __bool__(s): return bool(s.__dict__['_d'])
    def __len__(s): return len(s.__dict__['_d'])
def _wrap(v):
    if isinstance(v, dict): return _AD(v)
    if isinstance(v, (list, tuple)): return [_wrap(x) for x in v]
    return v
class _Look(dict):
    def __getitem__(s, k):
        if dict.__contains__(s, k): return _wrap(dict.__getitem__(s, k))
        return ''
    def __contains__(s, k): return True
def _esc(v, dj):
    s = str(v)
    s = s.replace('&', '&amp;').replace('<', '&lt;').replace('>', '&gt;')
    return s.replace('"', '&quot;').replace("'", '&#x27;') if dj else s.replace('"', '&#34;').replace("'", '&#39;')
def _fil(name, v, args):
    if name == 'upper': return str(v).upper()
    if name == 'lower': return str(v).lower()
    if name == 'title': return str(v).title()
    if name == 'capitalize': return str(v).capitalize()
    if name == 'length': return len(v)
    if name == 'first': return v[0]
    if name == 'last': return v[-1]
    if name == 'join': return (args[0] if args else '').join(str(x) for x in v)
    if name == 'default': return v if v not in ('', None, [], 0, False) else (args[0] if args else '')
    if name == 'safe': return _Safe(v)
    if name == 'floatformat': return ('%.' + str(args[0] if args else 1) + 'f') % float(v)
    raise ValueError('нет фильтра ' + name)
class _Safe(str): pass
def _expr(src, ctx, dj):
    parts = [p.strip() for p in re.split(r'\|(?=(?:[^"\']|"[^"]*"|\'[^\']*\')*$)', src)] if False else _split_pipe(src)
    v = eval(parts[0], {'__builtins__': {}}, ctx)
    for f in parts[1:]:
        m = _re.match(r'(\w+)\s*(?:[:(]\s*(.*?)\)?)?$', f)
        name, a = m.group(1), m.group(2)
        v = _fil(name, v, [eval(a, {'__builtins__': {}}, ctx)] if a else [])
    return v
def _split_pipe(s):
    out, cur, q = [], '', None
    for ch in s:
        if q:
            cur += ch
            if ch == q: q = None
        elif ch in '"\'': q = ch; cur += ch
        elif ch == '|': out.append(cur.strip()); cur = ''
        else: cur += ch
    out.append(cur.strip()); return out
def _render(tpl, data, dj=False):
    toks = _re.split(r'(\{\{.*?\}\}|\{%.*?%\})', tpl, flags=_re.S)
    def parse(i, end):
        nodes = []
        while i < len(toks):
            t = toks[i]
            if t.startswith('{%'):
                tag = t[2:-2].strip()
                w = tag.split()[0]
                if w in end: return nodes, i, w
                if w == 'for':
                    m = _re.match(r'for\s+(\w+)\s+in\s+(.+)', tag)
                    body, i, e = parse(i + 1, ('endfor', 'empty', 'else'))
                    other = []
                    if e in ('empty', 'else'): other, i, e = parse(i + 1, ('endfor',))
                    nodes.append(('for', m.group(1), m.group(2), body, other))
                elif w == 'if':
                    branches = []; cond = tag[2:].strip(); i0 = i
                    while True:
                        body, i, e = parse(i + 1, ('elif', 'else', 'endif'))
                        branches.append((cond, body))
                        if e == 'elif': cond = toks[i][2:-2].strip()[4:].strip()
                        elif e == 'else': cond = 'True'
                        else: break
                    nodes.append(('if', branches))
                else: pass
            elif t.startswith('{{'): nodes.append(('out', t[2:-2].strip()))
            elif t: nodes.append(('txt', t))
            i += 1
        return nodes, i, None
    nodes = parse(0, ())[0]
    def run(ns, ctx):
        o = ''
        for n in ns:
            if n[0] == 'txt': o += n[1]
            elif n[0] == 'out':
                v = _expr(n[1], ctx, dj)
                o += str(v) if isinstance(v, _Safe) else _esc(v, dj)
            elif n[0] == 'for':
                seq = list(eval(n[2], {'__builtins__': {}}, ctx)) if True else []
                if not seq: o += run(n[4], ctx)
                for k, x in enumerate(seq):
                    c = _Look(ctx); c[n[1]] = x
                    lp = {'index': k + 1, 'index0': k, 'first': k == 0, 'last': k == len(seq) - 1}
                    c['loop'] = _AD(lp); c['forloop'] = _AD({'counter': k + 1, 'counter0': k, 'first': k == 0, 'last': k == len(seq) - 1})
                    o += run(n[3], c)
            elif n[0] == 'if':
                for cond, body in n[1]:
                    if eval(cond, {'__builtins__': {}}, ctx): o += run(body, ctx); break
        return o
    base = _Look(); base.update(data)
    return run(nodes, base)
import re
re = _re

# ---------------- Flask ----------------
class _CI(dict):
    def __init__(s, d=None):
        super().__init__()
        for k, v in (d or {}).items(): s[k] = v
    def __setitem__(s, k, v): super().__setitem__(k.lower(), v)
    def __getitem__(s, k): return super().__getitem__(k.lower())
    def get(s, k, d=None): return super().get(k.lower(), d)
    def __contains__(s, k): return super().__contains__(k.lower())
class _Args(dict):
    def get(s, k, default=None, type=None):
        if k not in s: return default
        v = dict.__getitem__(s, k)
        if type is None: return v
        try: return type(v)
        except Exception: return default
    def getlist(s, k): return [dict.__getitem__(s, k)] if k in s else []
_STAT = {200: 'OK', 201: 'CREATED', 204: 'NO CONTENT', 302: 'FOUND', 308: 'PERMANENT REDIRECT', 400: 'BAD REQUEST', 401: 'UNAUTHORIZED', 403: 'FORBIDDEN', 404: 'NOT FOUND', 405: 'METHOD NOT ALLOWED', 409: 'CONFLICT', 422: 'UNPROCESSABLE ENTITY', 500: 'INTERNAL SERVER ERROR'}
class HTTPException(Exception):
    def __init__(s, code, description=None): s.code = code; s.description = description or _STAT.get(code, '').title()
class Response:
    def __init__(s, response='', status=200, headers=None, mimetype=None):
        s.data = response.encode() if isinstance(response, str) else bytes(response)
        s.status_code = status; s.headers = _CI(headers or {}); s.mimetype = mimetype or 'text/html'
        s.headers.setdefault('content-type', s.mimetype) if hasattr(s.headers, 'setdefault') else None
    status = property(lambda s: '%d %s' % (s.status_code, _STAT.get(s.status_code, '')))
    text = property(lambda s: s.data.decode())
    def get_data(s, as_text=False): return s.data.decode() if as_text else s.data
    def get_json(s, silent=False):
        try: return _json.loads(s.data.decode())
        except Exception:
            if silent: return None
            raise
    json = property(lambda s: s.get_json())
class _Request:
    method = 'GET'; path = '/'; _json = None; remote_addr = '127.0.0.1'
    def __init__(s): s.args = _Args(); s.form = {}; s.headers = _CI()
    def get_json(s, silent=False, force=False):
        if s._json is None and not silent: raise HTTPException(415, 'Unsupported Media Type')
        return s._json
    json = property(lambda s: s.get_json())
    is_json = property(lambda s: s._json is not None)
request = _Request()
def jsonify(*a, **kw):
    data = a[0] if len(a) == 1 and not kw else (list(a) if a else kw)
    return Response(_json.dumps(data, separators=(',', ':'), sort_keys=True, ensure_ascii=False) + '\n', 200, mimetype='application/json')
def abort(code, description=None): raise HTTPException(code, description)
def redirect(location, code=302):
    r = Response('', code); r.headers['location'] = location; return r
def make_response(*a):
    return _mk(a if len(a) > 1 else a[0])
def render_template_string(src, **ctx): return _render(src, ctx, False)
def _mk(rv):
    if isinstance(rv, tuple):
        body = rv[0]; status = 200; hd = None
        for x in rv[1:]:
            if isinstance(x, int): status = x
            elif isinstance(x, dict): hd = x
        r = _mk(body); r.status_code = status
        if hd: [r.headers.__setitem__(k, v) for k, v in hd.items()]
        return r
    if isinstance(rv, Response): return rv
    if isinstance(rv, (dict, list)): return jsonify(rv)
    if isinstance(rv, str): return Response(rv)
    raise TypeError('The view function did not return a valid response.')
def _compile(rule):
    names = []; conv = {'int': (r'\d+', int), 'float': (r'\d+\.\d+', float), 'string': (r'[^/]+', str), 'path': (r'.+', str)}
    def sub(m):
        c = m.group(1) or 'string'; n = m.group(2); names.append((n, conv[c][1])); return '(?P<%s>%s)' % (n, conv[c][0])
    return _re.compile('^' + _re.sub(r'<(?:(\w+):)?(\w+)>', sub, rule) + '$'), names
class _Route:
    def route(s, rule, methods=None, **kw):
        def deco(f):
            s._add(rule, f, methods or ['GET']); return f
        return deco
    def get(s, r, **k): return s.route(r, methods=['GET'])
    def post(s, r, **k): return s.route(r, methods=['POST'])
    def put(s, r, **k): return s.route(r, methods=['PUT'])
    def patch(s, r, **k): return s.route(r, methods=['PATCH'])
    def delete(s, r, **k): return s.route(r, methods=['DELETE'])
class Blueprint(_Route):
    def __init__(s, name, import_name, url_prefix=None): s.name = name; s.url_prefix = url_prefix or ''; s.rules = []
    def _add(s, rule, f, methods): s.rules.append((rule, f, methods))
class Flask(_Route):
    def __init__(s, name='app', **kw):
        s.name = name; s.config = {}; s.testing = False; s._rules = []; s._err = {}; s._before = []; s._after = []
    def _add(s, rule, f, methods):
        rx, names = _compile(rule); s._rules.append((rule, rx, names, [m.upper() for m in methods] + (['HEAD', 'OPTIONS'] if 'GET' in methods else []), f))
    def register_blueprint(s, bp, url_prefix=None):
        for rule, f, m in bp.rules: s._add((url_prefix if url_prefix is not None else bp.url_prefix) + rule, f, m)
    def errorhandler(s, code):
        def deco(f): s._err[code] = f; return f
        return deco
    def before_request(s, f): s._before.append(f); return f
    def after_request(s, f): s._after.append(f); return f
    def run(s, *a, **k): pass
    def test_client(s): return _Client(s)
    def _dispatch(s, method, path):
        allowed = False
        for rule, rx, names, ms, f in s._rules:
            m = rx.match(path)
            if not m and rule.endswith('/') and rx.match(path + '/'):
                return redirect(path + '/', 308)
            if m:
                if method not in ms: allowed = True; continue
                kw = {n: c(m.group(n)) for n, c in names}
                for b in s._before:
                    r = b()
                    if r is not None: return _mk(r)
                return _mk(f(**kw))
        raise HTTPException(405 if allowed else 404)
    def _handle(s, method, path):
        try: r = s._dispatch(method, path)
        except HTTPException as e:
            h = s._err.get(e.code)
            r = _mk(h(e)) if h else Response('<!doctype html>\n<title>%d %s</title>\n<h1>%s</h1>\n<p>%s</p>\n' % (e.code, _STAT.get(e.code, '').title(), _STAT.get(e.code, '').title(), e.description), e.code)
            if h and isinstance(h(e), tuple) is False and r.status_code == 200: r.status_code = e.code if False else r.status_code
        except Exception as e:
            if s.testing: raise
            h = s._err.get(500)
            r = _mk(h(e)) if h else Response('Internal Server Error', 500)
        for a in s._after: r = a(r) or r
        return r
class _Client:
    def __init__(s, app): s.app = app
    def open(s, method, path, json=None, data=None, query_string=None, headers=None):
        q = ''
        if '?' in path: path, q = path.split('?', 1)
        args = _Args()
        if q:
            for p in q.split('&'):
                if p: k, _, v = p.partition('='); args[k] = v
        if isinstance(query_string, dict): args.update({k: str(v) for k, v in query_string.items()})
        request.method = method; request.path = path; request.args = args
        request.form = dict(data) if isinstance(data, dict) else {}
        request._json = json; request.headers = _CI(headers or {})
        return s.app._handle(method, path)
    def get(s, p, **k): return s.open('GET', p, **k)
    def post(s, p, **k): return s.open('POST', p, **k)
    def put(s, p, **k): return s.open('PUT', p, **k)
    def patch(s, p, **k): return s.open('PATCH', p, **k)
    def delete(s, p, **k): return s.open('DELETE', p, **k)
_mod('flask', Flask=Flask, request=request, jsonify=jsonify, abort=abort, redirect=redirect, make_response=make_response,
     render_template_string=render_template_string, Blueprint=Blueprint, Response=Response)

# ---------------- Django ----------------
class Http404(Exception): pass
class HttpResponse:
    def __init__(s, content='', status=200, content_type='text/html; charset=utf-8'):
        s.content = content.encode() if isinstance(content, str) else bytes(content); s.status_code = status; s.headers = _CI({'content-type': content_type})
    def json(s): return _json.loads(s.content.decode())
    def __getitem__(s, k): return s.headers[k]
    def __setitem__(s, k, v): s.headers[k] = v
class JsonResponse(HttpResponse):
    def __init__(s, data, status=200, safe=True):
        if safe and not isinstance(data, dict): raise TypeError('In order to allow non-dict objects to be serialized set the safe parameter to False.')
        HttpResponse.__init__(s, _json.dumps(data, ensure_ascii=False), status, 'application/json')
class HttpRequest:
    def __init__(s, method='GET', path='/', GET=None, POST=None, body=b'', headers=None):
        s.method = method; s.path = path; s.GET = _QD(GET or {}); s.POST = _QD(POST or {}); s.body = body; s.headers = _CI(headers or {})
class _QD(dict):
    def get(s, k, d=None): return dict.get(s, k, d)
    def getlist(s, k): return [s[k]] if k in s else []
def _dconv(rule):
    names = []; conv = {'int': (r'\d+', int), 'str': (r'[^/]+', str), 'slug': (r'[-\w]+', str), 'path': (r'.+', str)}
    def sub(m):
        c = m.group(1) or 'str'; n = m.group(2); names.append((n, conv[c][1])); return '(?P<%s>%s)' % (n, conv[c][0])
    return _re.compile('^' + _re.sub(r'<(?:(\w+):)?(\w+)>', sub, rule) + '$'), names
class _Path:
    def __init__(s, route, view, name=None): s.route = route; s.view = view; s.name = name; s.rx, s.names = _dconv(route)
def path(route, view, name=None): return _Path(route, view, name)
def reverse_in(urls, name, **kw):
    for p in urls:
        if p.name == name:
            r = p.route
            for k, v in kw.items(): r = _re.sub(r'<(?:\w+:)?%s>' % k, str(v), r)
            return '/' + r
    raise KeyError('NoReverseMatch: ' + name)
class _DClient:
    def __init__(s, urlpatterns=None): s.urls = urlpatterns or []
    def _call(s, method, p, GET=None, POST=None, body=b'', content_type=None):
        q = ''
        if '?' in p: p, q = p.split('?', 1)
        g = dict(GET or {})
        for part in q.split('&'):
            if part: k, _, v = part.partition('='); g[k] = v
        req = HttpRequest(method, p, g, POST, body)
        for u in s.urls:
            m = u.rx.match(p.lstrip('/'))
            if m:
                try: return u.view(req, **{n: c(m.group(n)) for n, c in u.names})
                except Http404: return HttpResponse('<h1>Not Found</h1>', 404)
        return HttpResponse('<h1>Not Found</h1>', 404)
    def get(s, p, data=None): return s._call('GET', p, GET=data)
    def post(s, p, data=None, content_type=None):
        if content_type == 'application/json':
            body = data.encode() if isinstance(data, str) else (data if isinstance(data, bytes) else _json.dumps(data).encode())
            return s._call('POST', p, body=body)
        return s._call('POST', p, POST=data)
    def delete(s, p): return s._call('DELETE', p)
def require_http_methods(methods):
    def deco(f):
        def w(request, *a, **k):
            if request.method not in methods: return HttpResponse('', 405)
            return f(request, *a, **k)
        return w
    return deco
class Template:
    def __init__(s, src): s.src = src
    def render(s, ctx=None): return _render(s.src, ctx.d if isinstance(ctx, Context) else (ctx or {}), True)
class Context:
    def __init__(s, d=None): s.d = d or {}
CASCADE = 'CASCADE'
class _NoDef: pass
_NO = _NoDef()
class Field:
    kind = 'str'
    def __init__(s, *a, default=_NO, null=False, blank=False, max_length=None, primary_key=False, **kw):
        s.default = default; s.null = null
        if a and isinstance(a[0], (type, str)): s.to = a[0]
        else: s.to = None
        s.kw = kw
    def make_default(s):
        if s.default is not _NO: return s.default() if callable(s.default) else s.default
        return None if s.null else s.empty
    empty = ''
class CharField(Field): pass
class TextField(Field): pass
class EmailField(Field): pass
class IntegerField(Field): empty = None
class FloatField(Field): empty = None
class BooleanField(Field): empty = False
class DateField(Field): empty = None
class DateTimeField(Field): empty = None
class ForeignKey(Field):
    empty = None
    def __init__(s, to, on_delete=None, related_name=None, **kw): Field.__init__(s, to, **kw); s.related_name = related_name
class _Rel:
    def __init__(s, model, fname, owner): s.model, s.fname, s.owner = model, fname, owner
    def all(s): return QuerySet(s.model, [o for o in s.model._store if getattr(o, s.fname) is s.owner or (getattr(o, s.fname) is not None and getattr(o, s.fname).id == s.owner.id)])
    def filter(s, **k): return s.all().filter(**k)
    def count(s): return len(s.all())
    def create(s, **k): return s.model.objects.create(**{s.fname: s.owner}, **k)
class ModelBase(type):
    def __new__(m, name, bases, ns):
        cls = super().__new__(m, name, bases, ns)
        if name == 'Model': return cls
        cls._fields = {k: v for k, v in ns.items() if isinstance(v, Field)}
        for k in cls._fields: delattr(cls, k)
        cls._store = []; cls._next = 1
        cls.DoesNotExist = type('DoesNotExist', (Exception,), {}); cls.MultipleObjectsReturned = type('MultipleObjectsReturned', (Exception,), {})
        cls.objects = Manager(cls)
        for k, f in cls._fields.items():
            if isinstance(f, ForeignKey) and isinstance(f.to, type):
                setattr(f.to, f.related_name or name.lower() + '_set', property(lambda self, c=cls, k=k: _Rel(c, k, self)))
        return cls
class Model(metaclass=ModelBase):
    def __init__(s, **kw):
        s.id = kw.pop('id', None); s.pk = None
        for k, f in s._fields.items():
            if k in kw: v = kw.pop(k)
            elif k + '_id' in kw: v = kw.pop(k + '_id')
            else: v = f.make_default()
            setattr(s, k, v)
        if kw: raise TypeError('Model() got unexpected keyword arguments: ' + ', '.join(kw))
    def save(s):
        if s.id is None:
            s.id = type(s)._next; type(s)._next += 1; type(s)._store.append(s)
        elif s not in type(s)._store: type(s)._store.append(s)
    def delete(s):
        if s in type(s)._store: type(s)._store.remove(s)
    pk = property(lambda s: s.id, lambda s, v: None)
    def __str__(s): return '%s object (%s)' % (type(s).__name__, s.id)
    def __repr__(s): return '<%s: %s>' % (type(s).__name__, s)
def _get(o, key):
    return getattr(o, key)
def _match(o, k, v):
    parts = k.split('__'); op = 'exact'
    if parts[-1] in ('exact', 'iexact', 'contains', 'icontains', 'startswith', 'istartswith', 'endswith', 'gt', 'gte', 'lt', 'lte', 'in', 'isnull'): op = parts.pop()
    x = o
    for p in parts:
        x = getattr(x, 'id' if p == 'pk' else p)
    if isinstance(v, Model): v = v.id; x = x.id if isinstance(x, Model) else x
    if op == 'exact': return x == v
    if op == 'iexact': return str(x).lower() == str(v).lower()
    if op == 'contains': return v in x
    if op == 'icontains': return str(v).lower() in str(x).lower()
    if op == 'startswith': return str(x).startswith(v)
    if op == 'istartswith': return str(x).lower().startswith(str(v).lower())
    if op == 'endswith': return str(x).endswith(v)
    if op == 'gt': return x > v
    if op == 'gte': return x >= v
    if op == 'lt': return x < v
    if op == 'lte': return x <= v
    if op == 'in': return x in v
    if op == 'isnull': return (x is None) == v
class Q:
    def __init__(s, *a, **k): s.k = k; s.op = 'and'; s.ch = list(a); s.neg = False
    def __or__(s, o): q = Q(s, o); q.op = 'or'; return q
    def __and__(s, o): return Q(s, o)
    def __invert__(s): q = Q(*s.ch, **s.k); q.op = s.op; q.neg = not s.neg; return q
    def test(s, o):
        parts = [c.test(o) for c in s.ch] + [_match(o, a, b) for a, b in s.k.items()]
        r = any(parts) if s.op == 'or' else all(parts)
        return (not r) if s.neg else r
class _Agg:
    def __init__(s, f): s.f = f
    def vals(s, items): return [getattr(o, s.f) for o in items if getattr(o, s.f) is not None]
class Sum(_Agg):
    def calc(s, it): v = s.vals(it); return sum(v) if v else None
class Count(_Agg):
    def calc(s, it): return len(s.vals(it))
class Avg(_Agg):
    def calc(s, it): v = s.vals(it); return sum(v) / len(v) if v else None
class Max(_Agg):
    def calc(s, it): v = s.vals(it); return max(v) if v else None
class Min(_Agg):
    def calc(s, it): v = s.vals(it); return min(v) if v else None
class QuerySet:
    def __init__(s, model, items): s.model = model; s.items = list(items)
    def __iter__(s): return iter(s.items)
    def __len__(s): return len(s.items)
    def __getitem__(s, i): return QuerySet(s.model, s.items[i]) if isinstance(i, slice) else s.items[i]
    def __repr__(s): return '<QuerySet %r>' % (s.items,)
    def all(s): return QuerySet(s.model, s.items)
    def filter(s, *q, **k): return QuerySet(s.model, [o for o in s.items if all(x.test(o) for x in q) and all(_match(o, a, b) for a, b in k.items())])
    def exclude(s, *q, **k): return QuerySet(s.model, [o for o in s.items if not (all(x.test(o) for x in q) and all(_match(o, a, b) for a, b in k.items()))])
    def aggregate(self, **k): return {n: a.calc(self.items) for n, a in k.items()}
    def select_related(s, *a): return s
    def prefetch_related(s, *a): return s
    def order_by(s, *f):
        items = list(s.items)
        for fld in reversed(f):
            r = fld.startswith('-'); n = fld.lstrip('-'); items.sort(key=lambda o: getattr(o, n), reverse=r)
        return QuerySet(s.model, items)
    def get(s, *q, **k):
        r = s.filter(*q, **k).items
        if not r: raise s.model.DoesNotExist('%s matching query does not exist.' % s.model.__name__)
        if len(r) > 1: raise s.model.MultipleObjectsReturned('get() returned more than one %s' % s.model.__name__)
        return r[0]
    def count(s): return len(s.items)
    def exists(s): return bool(s.items)
    def first(s): return s.items[0] if s.items else None
    def last(s): return s.items[-1] if s.items else None
    def values_list(s, *f, flat=False):
        return [getattr(o, f[0]) for o in s.items] if flat else [tuple(getattr(o, x) for x in f) for o in s.items]
    def update(s, **k):
        for o in s.items:
            for a, b in k.items(): setattr(o, a, b)
        return len(s.items)
    def delete(s):
        n = len(s.items)
        for o in list(s.items): o.delete()
        return (n, {})
class Manager(QuerySet):
    def __init__(s, model): s.model = model
    items = property(lambda s: s.model._store)
    def create(s, **k): o = s.model(**k); o.save(); return o
    def get_or_create(s, defaults=None, **k):
        try: return s.get(**k), False
        except s.model.DoesNotExist: return s.create(**{**k, **(defaults or {})}), True
def get_object_or_404(model, **k):
    try: return model.objects.get(**k)
    except model.DoesNotExist: raise Http404('No %s matches the given query.' % model.__name__)
_dj = _mod('django'); _m_http = _mod('django.http', HttpResponse=HttpResponse, JsonResponse=JsonResponse, Http404=Http404, HttpRequest=HttpRequest)
_mod('django.urls', path=path)
_mod('django.test', Client=_DClient)
_mod('django.shortcuts', get_object_or_404=get_object_or_404)
_mod('django.template', Template=Template, Context=Context)
class View:
    @classmethod
    def as_view(cls, **kw):
        def f(request, *a, **k):
            h = getattr(cls(), request.method.lower(), None)
            return h(request, *a, **k) if h else HttpResponse('', 405)
        return f
import hashlib as _hl, os as _os
def make_password(pw, salt=None, iters=1000):
    salt = salt or _os.urandom(4).hex()
    return 'pbkdf2_sha256$%d$%s$%s' % (iters, salt, _hl.pbkdf2_hmac('sha256', pw.encode(), salt.encode(), iters).hex())
def check_password(pw, enc):
    _, it, salt, _h = enc.split('$'); return make_password(pw, salt, int(it)) == enc
_mod('django.views', View=View); _mod('django.contrib'); _mod('django.contrib.auth'); _mod('django.contrib.auth.hashers', make_password=make_password, check_password=check_password); _mod('django.views.decorators'); _mod('django.views.decorators.http', require_http_methods=require_http_methods, require_GET=require_http_methods(['GET']), require_POST=require_http_methods(['POST']))
_mod('django.db'); _models = _mod('django.db.models', Model=Model, CharField=CharField, TextField=TextField, IntegerField=IntegerField, FloatField=FloatField, BooleanField=BooleanField, DateField=DateField, DateTimeField=DateTimeField, EmailField=EmailField, ForeignKey=ForeignKey, CASCADE=CASCADE, Q=Q, Sum=Sum, Count=Count, Avg=Avg, Max=Max, Min=Min)
_dj.http = _m_http

# ---------------- FastAPI + pydantic ----------------
import inspect as _insp, typing as _typing
class ValidationError(ValueError): pass
def _coerce(t, v, n):
    if getattr(t, '__origin__', None) is _typing.Union:
        args = t.__args__
        if v is None and type(None) in args: return None
        for a in args:
            if a is type(None): continue
            try: return _coerce(a, v, n)
            except ValidationError: pass
        raise ValidationError(n + ': неверный тип')
    if t is bool:
        if isinstance(v, bool): return v
        raise ValidationError(n + ': нужен bool')
    if t is int:
        if isinstance(v, bool): raise ValidationError(n + ': нужен int')
        try: return int(v) if not isinstance(v, float) or v == int(v) else (_ for _ in ()).throw(ValueError())
        except (ValueError, TypeError): raise ValidationError(n + ': нужен int')
    if t is float:
        try: return float(v)
        except (ValueError, TypeError): raise ValidationError(n + ': нужен float')
    if t is str:
        if isinstance(v, str): return v
        raise ValidationError(n + ': нужна строка')
    return v
class BaseModel:
    _fields_model = True
    @classmethod
    def _ann(cls):
        ann = {}
        for c in reversed(cls.__mro__): ann.update(getattr(c, '__annotations__', {}))
        ann.pop('_fields_model', None); return ann
    def __init__(s, **kw):
        for n, t in type(s)._ann().items():
            if n in kw: setattr(s, n, _coerce(t, kw[n], n))
            elif hasattr(type(s), n): setattr(s, n, getattr(type(s), n))
            else: raise ValidationError(n + ': обязательное поле')
    def model_dump(s): return {n: getattr(s, n) for n in type(s)._ann()}
    dict = model_dump
    def __repr__(s): return type(s).__name__ + '(' + ', '.join('%s=%r' % kv for kv in s.model_dump().items()) + ')'
def _dump(r):
    if isinstance(r, BaseModel): return r.model_dump()
    if isinstance(r, list): return [_dump(x) for x in r]
    return r
class FHTTPException(Exception):
    def __init__(s, status_code, detail=None): s.status_code = status_code; s.detail = detail
class _FResp:
    def __init__(s, code, data): s.status_code = code; s._d = data; s.text = _json.dumps(data, ensure_ascii=False)
    def json(s): return s._d
def _fconv(v, ann):
    if ann is int: return int(v)
    if ann is float: return float(v)
    if ann is bool: return str(v).lower() in ('1', 'true', 'yes', 'on')
    return v
def _frun(r):
    if _insp.iscoroutine(r):
        try:
            while True: r.send(None)
        except StopIteration as e: return e.value
    return r
class _Dep:
    def __init__(s, dep): s.dep = dep
def Depends(dep): return _Dep(dep)
class _Hdr:
    def __init__(s, default=None): s.default = default
def Header(default=None): return _Hdr(default)
class BackgroundTasks:
    def __init__(s): s.t = []
    def add_task(s, fn, *a, **k): s.t.append((fn, a, k))
class FastAPI:
    def __init__(s, **kw): s.routes = []
    def _reg(s, method, path, status, rm):
        names = []
        rx = _re.sub(r'\{(\w+)\}', lambda m: (names.append(m.group(1)) or '(?P<%s>[^/]+)' % m.group(1)), path)
        def deco(f): s.routes.append((method, _re.compile('^' + rx + '$'), names, f, status, rm)); return f
        return deco
    def get(s, p, status_code=200, response_model=None, **k): return s._reg('GET', p, status_code, response_model)
    def post(s, p, status_code=200, response_model=None, **k): return s._reg('POST', p, status_code, response_model)
    def put(s, p, status_code=200, response_model=None, **k): return s._reg('PUT', p, status_code, response_model)
    def patch(s, p, status_code=200, response_model=None, **k): return s._reg('PATCH', p, status_code, response_model)
    def delete(s, p, status_code=200, response_model=None, **k): return s._reg('DELETE', p, status_code, response_model)
    def _build(s, f, ctx):
        names, mt, q, body, hd, bt = ctx
        kw = {}
        for n, p in _insp.signature(f).parameters.items():
            ann = p.annotation
            if isinstance(p.default, _Dep): kw[n] = _frun(p.default.dep(**s._build(p.default.dep, ctx)))
            elif isinstance(p.default, _Hdr):
                v = hd.get(n.replace('_', '-').lower(), p.default.default)
                kw[n] = v
            elif ann is BackgroundTasks: kw[n] = bt
            elif n in names: kw[n] = _fconv(mt.group(n), ann)
            elif isinstance(ann, type) and hasattr(ann, '_fields_model'): kw[n] = ann(**(body or {}))
            elif n in q: kw[n] = _fconv(q[n], ann)
            elif p.default is not _insp.Parameter.empty: kw[n] = p.default
            else: raise ValueError('поле ' + n + ' обязательно')
        return kw
    def _handle(s, method, url, body, headers=None):
        path, _, qs = url.partition('?'); q = {}
        for part in qs.split('&'):
            if part: k, _, v = part.partition('='); q[k] = v
        hd = {k.lower(): v for k, v in (headers or {}).items()}
        wrong = False
        for m, rx, names, f, status, rm in s.routes:
            mt = rx.match(path)
            if not mt: continue
            if m != method: wrong = True; continue
            bt = BackgroundTasks()
            try:
                try: kw = s._build(f, (names, mt, q, body, hd, bt))
                except (ValueError, TypeError) as e: return _FResp(422, {'detail': [{'msg': str(e)}]})
                res = _dump(_frun(f(**kw)))
            except FHTTPException as e: return _FResp(e.status_code, {'detail': e.detail})
            if rm is not None and isinstance(res, dict):
                res = {k: res[k] for k in rm._ann() if k in res}
            for fn, a, k in bt.t: _frun(fn(*a, **k))
            return _FResp(status, res)
        return _FResp(405 if wrong else 404, {'detail': 'Method Not Allowed' if wrong else 'Not Found'})
class TestClient:
    def __init__(s, app): s.app = app
    def get(s, u, headers=None): return s.app._handle('GET', u, None, headers)
    def post(s, u, json=None, headers=None): return s.app._handle('POST', u, json, headers)
    def put(s, u, json=None, headers=None): return s.app._handle('PUT', u, json, headers)
    def patch(s, u, json=None, headers=None): return s.app._handle('PATCH', u, json, headers)
    def delete(s, u, headers=None): return s.app._handle('DELETE', u, None, headers)
_mod('fastapi', FastAPI=FastAPI, HTTPException=FHTTPException, Depends=Depends, Header=Header, BackgroundTasks=BackgroundTasks); _mod('fastapi.testclient', TestClient=TestClient)
_mod('pydantic', BaseModel=BaseModel, ValidationError=ValidationError)

# ---------------- Redis (в памяти, время двигаем вручную) ----------------
import fnmatch as _fn
class Redis:
    def __init__(s, host='localhost', port=6379, db=0, decode_responses=True, **k): s.d = {}; s.exp = {}; s.now = 0
    def tick(s, sec): s.now += sec
    def _chk(s, k):
        if k in s.exp and s.exp[k] <= s.now: s.d.pop(k, None); s.exp.pop(k, None)
    def set(s, k, v, ex=None, nx=False):
        s._chk(k)
        if nx and k in s.d: return None
        s.d[k] = str(v); s.exp.pop(k, None)
        if ex: s.exp[k] = s.now + ex
        return True
    def setex(s, k, sec, v): return s.set(k, v, ex=sec)
    def get(s, k): s._chk(k); return s.d.get(k)
    def delete(s, *ks):
        n = 0
        for k in ks:
            s._chk(k)
            if k in s.d: del s.d[k]; s.exp.pop(k, None); n += 1
        return n
    def exists(s, *ks):
        for k in ks: s._chk(k)
        return sum(1 for k in ks if k in s.d)
    def incr(s, k, a=1):
        s._chk(k); v = int(s.d.get(k, 0)) + a; s.d[k] = str(v); return v
    def decr(s, k, a=1): return s.incr(k, -a)
    def incrby(s, k, a): return s.incr(k, a)
    def expire(s, k, sec):
        s._chk(k)
        if k not in s.d: return False
        s.exp[k] = s.now + sec; return True
    def ttl(s, k):
        s._chk(k)
        if k not in s.d: return -2
        return int(s.exp[k] - s.now) if k in s.exp else -1
    def keys(s, pattern='*'):
        for k in list(s.d): s._chk(k)
        return sorted(k for k in s.d if _fn.fnmatch(k, pattern))
    def flushdb(s): s.d.clear(); s.exp.clear(); return True
    def _l(s, k):
        s._chk(k); return s.d.setdefault(k, [])
    def lpush(s, k, *v):
        l = s._l(k)
        for x in v: l.insert(0, str(x))
        return len(l)
    def rpush(s, k, *v): l = s._l(k); l.extend(str(x) for x in v); return len(l)
    def lpop(s, k): l = s._l(k); return l.pop(0) if l else None
    def rpop(s, k): l = s._l(k); return l.pop() if l else None
    def llen(s, k): return len(s._l(k))
    def lrange(s, k, a, b):
        l = s._l(k); b = len(l) + b if b < 0 else b
        a = len(l) + a if a < 0 else a
        return l[a:b + 1]
    def _s(s, k): s._chk(k); return s.d.setdefault(k, set())
    def sadd(s, k, *v): st = s._s(k); n = len(st); st.update(str(x) for x in v); return len(st) - n
    def smembers(s, k): return set(s._s(k))
    def sismember(s, k, v): return str(v) in s._s(k)
    def srem(s, k, *v): st = s._s(k); n = len(st); st.difference_update(str(x) for x in v); return n - len(st)
    def scard(s, k): return len(s._s(k))
    def sinter(s, *ks): return set.intersection(*[s._s(k) for k in ks])
    def sunion(s, *ks): return set.union(*[s._s(k) for k in ks])
    def _h(s, k): s._chk(k); return s.d.setdefault(k, {})
    def hset(s, k, field=None, value=None, mapping=None):
        h = s._h(k); n = 0
        for f, v in ({field: value} if field is not None else {}).items(): n += f not in h; h[f] = str(v)
        for f, v in (mapping or {}).items(): n += f not in h; h[f] = str(v)
        return n
    def hget(s, k, f): return s._h(k).get(f)
    def hgetall(s, k): return dict(s._h(k))
    def hdel(s, k, *f): h = s._h(k); n = sum(1 for x in f if h.pop(x, None) is not None); return n
    def hincrby(s, k, f, a=1): h = s._h(k); h[f] = str(int(h.get(f, 0)) + a); return int(h[f])
    def hlen(s, k): return len(s._h(k))
    def zadd(s, k, mapping):
        z = s._h(k)
        for m, sc in mapping.items(): z[m] = sc
        return len(mapping)
    def zincrby(s, k, a, m): z = s._h(k); z[m] = z.get(m, 0) + a; return z[m]
    def zrange(s, k, a, b, withscores=False, desc=False):
        z = s._h(k); items = sorted(z.items(), key=lambda x: (x[1], x[0]), reverse=desc)
        b = len(items) + b if b < 0 else b
        items = items[a:b + 1]
        return items if withscores else [m for m, _ in items]
    def zrevrange(s, k, a, b, withscores=False): return s.zrange(k, a, b, withscores, desc=True)
_mod('redis', Redis=Redis)
