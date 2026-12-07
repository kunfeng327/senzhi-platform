# -*- coding: utf-8 -*-
"""
接口冒烟测试：以各角色演示账号登录，检查关键接口的返回码。

用法：python tests/smoke_test.py [http://127.0.0.1:8090/senzhi]
只读检查，不修改业务数据（登录除外）。
"""
import json
import sys
import urllib.error
import urllib.parse
import urllib.request
import http.cookiejar

BASE = sys.argv[1] if len(sys.argv) > 1 else 'http://127.0.0.1:8090/senzhi'
PASSWORD = '123456'

results = []


class Client:
    def __init__(self):
        self.jar = http.cookiejar.CookieJar()
        self.opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(self.jar))

    def call(self, method, path, body=None):
        data = json.dumps(body).encode() if body is not None else None
        req = urllib.request.Request(BASE + path, data=data, method=method)
        if data is not None:
            req.add_header('Content-Type', 'application/json')
        try:
            with self.opener.open(req, timeout=30) as res:
                raw = res.read()
                return res.status, json.loads(raw) if 'json' in res.headers.get('Content-Type', '').lower() else raw
        except urllib.error.HTTPError as err:
            raw = err.read()
            try:
                return err.code, json.loads(raw)
            except ValueError:
                return err.code, raw

    def login(self, username, password=PASSWORD):
        status, data = self.call('POST', '/api/auth/login', {'username': username, 'password': password})
        return status == 200 and data.get('code') == 200


def check(name, ok, detail=''):
    results.append((name, bool(ok), detail))
    print(('PASS ' if ok else 'FAIL ') + name + ((' :: ' + str(detail)[:200]) if not ok and detail else ''))


def get_json(client, path):
    status, data = client.call('GET', path)
    return status == 200 and isinstance(data, dict) and data.get('code') == 200, (data or {}).get('data') if isinstance(data, dict) else data, (data or {}).get('message') if isinstance(data, dict) else data


def main():
    guest = Client()
    # 游客
    check('游客 健康检查', get_json(guest, '/api/health')[0])
    check('游客 数据库检查', get_json(guest, '/api/health/db')[0])
    check('游客 物种列表', get_json(guest, '/api/species/page?pageSize=5')[1]['total'] >= 30)
    ok, data, _ = get_json(guest, '/api/species/16')
    check('游客 物种详情', ok and data['name'] == '银杏' and data['speciesNo'] == 'SP0016'
          and data['scientificName'] == 'Ginkgo biloba' and data['sampleStats']['image'] >= 1,
          {k: data.get(k) for k in ('speciesNo', 'scientificName', 'protectionLevel', 'sampleStats')} if ok else data)
    ok, data, _ = get_json(guest, '/api/species/taxa/tree')
    check('游客 分类树', ok and len(data['tree']) == 2 and len(data['tree'][0]['children']) > 0, ok)
    ok, data, _ = get_json(guest, '/api/species/taxa/tree?kw=' + urllib.parse.quote('银杏科'))
    check('游客 分类树搜索定位', ok and any(m['name'] == '银杏科' for m in data['matches']) and data['expandIds'], ok)
    ok, data, _ = get_json(guest, '/api/species/16/graph')
    check('游客 知识关系图', ok and len(data['nodes']) > 3 and len(data['edges']) > 3, ok)
    check('游客 样本库', get_json(guest, '/api/species/samples?pageSize=5')[1]['total'] >= 60)
    check('游客 待鉴定样本', get_json(guest, '/api/species/samples?pending=1')[1]['total'] >= 10)
    status, _ = guest.call('GET', '/api/admin/users')
    check('游客 访问受限接口返回 401', status == 401)
    with guest.opener.open(BASE + '/pages/auth/users', timeout=30) as res:
        check('游客 直接访问受限页面被重定向到登录页', '/login.jsp' in res.geturl(), res.geturl())

    accounts = {
        'admin': ('SUPER_ADMIN', '/pages/statistics/overview'),
        'manager': ('ADMIN', '/pages/auth/users'),
        'chenbai': ('ORG_MANAGER', '/pages/area/areas'),
        'baiyang': ('WORKER', '/pages/task/my'),
        'sumulan': ('EXPERT', '/pages/expert/questions'),
        'zhoul': ('USER', '/pages/home/mine'),
    }
    clients = {}
    for username, (role, home) in accounts.items():
        c = Client()
        ok = c.login(username)
        clients[username] = c
        status, data = c.call('GET', '/api/auth/me')
        me = data.get('data') if isinstance(data, dict) else None
        check('登录 %s(%s)' % (username, role), ok and me and role in me['roles'] and me['home'] == home,
              (ok, me and me.get('roles'), me and me.get('home')))

    wrong = Client()
    check('错误密码被拒绝', not wrong.login('zhoul', 'wrong-password'))

    admin = clients['admin']
    ok, data, _ = get_json(admin, '/api/admin/users?pageSize=50')
    check('管理员 账号列表', ok and data['total'] >= 13, ok)
    ok, data, _ = get_json(admin, '/api/files/2100')
    check('管理员 读取私有文件记录', ok and data['visibility'] == 'PRIVATE', ok)
    with admin.opener.open(BASE + '/files/s0016.png', timeout=30) as res:
        check('管理员 下载公开图片', res.status == 200 and res.headers.get_content_type() == 'image/png',
              res.headers.get('Content-Type'))
    try:
        with clients['zhoul'].opener.open(BASE + '/files/proof01.png', timeout=30) as res:
            rejected = b'PNG' not in res.read()[:8]
    except urllib.error.HTTPError as err:
        rejected = err.code in (401, 403)
    check('普通用户 访问他人私有图片被拒绝', rejected)
    ok, data, _ = get_json(clients['sumulan'], '/api/auth/me')
    check('专家账号 仅含 EXPERT 与 USER 角色', set(data['roles']) == {'EXPERT', 'USER'}, data['roles'])
    status, _ = clients['zhoul'].call('GET', '/api/admin/logs')
    check('普通用户 访问日志被拒绝 403', status == 403)

    passed = sum(1 for r in results if r[1])
    print('\n%d/%d passed' % (passed, len(results)))
    sys.exit(0 if passed == len(results) else 1)


if __name__ == '__main__':
    main()
