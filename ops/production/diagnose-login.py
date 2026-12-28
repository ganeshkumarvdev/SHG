#!/usr/bin/env python3
"""Fresh HTTPS authentication probe. Python 3.6+, no external dependencies.

Reads a password privately, holds cookies only in memory and logs out after a
successful probe. Never prints credentials, CSRF tokens, cookies or reset tokens.
"""
import getpass
import http.cookiejar
import json
import urllib.error
import urllib.request

BASE = 'https://shg.gkbuilds.in'


def request(client, path, body=None, headers=None):
    payload = None if body is None else json.dumps(body).encode('utf-8')
    values = dict(headers or {})
    if payload is not None:
        values['Content-Type'] = 'application/json'
    query = urllib.request.Request(BASE + path, data=payload, headers=values)
    try:
        with client.open(query, timeout=25) as response:
            content = response.read()
            return response.getcode(), json.loads(content.decode('utf-8')) if content else {}
    except urllib.error.HTTPError as error:
        try:
            content = json.loads(error.read().decode('utf-8'))
        except (ValueError, UnicodeError):
            content = {}
        return error.code, content


def probe(login, password):
    client = urllib.request.build_opener(
        urllib.request.ProxyHandler({}),
        urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
    status, csrf = request(client, '/api/v1/auth/csrf')
    print('Fresh CSRF request: HTTP', status)
    if status != 200 or not csrf.get('headerName') or not csrf.get('token'):
        print('Fresh session setup failed; no login was attempted.')
        return 1
    status, result = request(client, '/api/v1/auth/login',
                             {'login': login, 'password': password},
                             {csrf['headerName']: csrf['token']})
    print('Fresh login: HTTP', status)
    if status != 200:
        # Deliberately omit arbitrary server details and all input/output secrets.
        for key in ('code', 'correlationId'):
            if isinstance(result.get(key), str):
                print(key + ':', result[key][:150])
        if status == 401:
            print('Server rejected credentials/account state; this is not a browser-only failure.')
        elif status == 403:
            print('Server rejected fresh login security checks; preserve this code for diagnosis.')
        elif status == 429:
            print('Rate limit reached. Wait at least five minutes before another probe.')
        return 1
    print('Server accepted the account. Password change required:',
          result.get('passwordChangeRequired'))
    status, csrf = request(client, '/api/v1/auth/csrf')
    if status == 200 and csrf.get('headerName') and csrf.get('token'):
        status, _ = request(client, '/api/v1/auth/logout', {},
                            {csrf['headerName']: csrf['token']})
        print('Diagnostic session logout: HTTP', status)
    else:
        print('Logout token unavailable; diagnostic cookies will be discarded.')
    return 0


if __name__ == '__main__':
    try:
        login = input('Login [shg-admin]: ').strip() or 'shg-admin'
        password = getpass.getpass('Password (not displayed): ')
        raise SystemExit(probe(login, password))
    except (urllib.error.URLError, TimeoutError, OSError):
        print('HTTPS connection failed; no credentials or response contents were printed.')
        raise SystemExit(1)
