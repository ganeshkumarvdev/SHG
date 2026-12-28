#!/usr/bin/env python3
"""Local VPS operator recovery for an existing active organization administrator.

Python 3.6+ and the deployed Java 17 application image. No HTTP endpoint.
Never changes roles, account activation, financial records or database schema.
Requires the existing operator's Docker access. Passwords are prompted privately;
only a bcrypt hash travels to psql via stdin, never command arguments or files.
"""
import getpass
import base64
import json
import os
import re
import subprocess
import sys
import tempfile
import uuid
import zipfile

# Compiled from the adjacent RecoveryPasswordHasher.java with javac --release 17.
# Only public helper code and the deployed crypto library enter the temporary directory.
HASHER_CLASS = 'yv66vgAAAD0AaAoAAgADBwAEDAAFAAYBABBqYXZhL2xhbmcvT2JqZWN0AQAGPGluaXQ+AQADKClWCQAIAAkHAAoMAAsADAEAEGphdmEvbGFuZy9TeXN0ZW0BAAJpbgEAFUxqYXZhL2lvL0lucHV0U3RyZWFtOwoADgAPBwAQDAARABIBABNqYXZhL2lvL0lucHV0U3RyZWFtAQAKcmVhZE5CeXRlcwEABShJKVtCBwAUAQAiamF2YS9sYW5nL0lsbGVnYWxBcmd1bWVudEV4Y2VwdGlvbggAFgEAF0ludmFsaWQgcGFzc3dvcmQgbGVuZ3RoCgATABgMAAUAGQEAFShMamF2YS9sYW5nL1N0cmluZzspVgcAGwEAEGphdmEvbGFuZy9TdHJpbmcJAB0AHgcAHwwAIAAhAQAhamF2YS9uaW8vY2hhcnNldC9TdGFuZGFyZENoYXJzZXRzAQAFVVRGXzgBABpMamF2YS9uaW8vY2hhcnNldC9DaGFyc2V0OwoAGgAjDAAFACQBAB8oW0JMamF2YS9uaW8vY2hhcnNldC9DaGFyc2V0OylWCgAmACcHACgMACkAKgEAEGphdmEvdXRpbC9BcnJheXMBAARmaWxsAQAGKFtCQilWCgAsAC0HAC4MAC8AMAEAMW9yZy9zcHJpbmdmcmFtZXdvcmsvc2VjdXJpdHkvY3J5cHRvL2JjcnlwdC9CQ3J5cHQBAAdnZW5zYWx0AQAVKEkpTGphdmEvbGFuZy9TdHJpbmc7CgAsADIMADMANAEABmhhc2hwdwEAOChMamF2YS9sYW5nL1N0cmluZztMamF2YS9sYW5nL1N0cmluZzspTGphdmEvbGFuZy9TdHJpbmc7CgAsADYMADcAOAEAB2NoZWNrcHcBACcoTGphdmEvbGFuZy9TdHJpbmc7TGphdmEvbGFuZy9TdHJpbmc7KVoHADoBAB9qYXZhL2xhbmcvSWxsZWdhbFN0YXRlRXhjZXB0aW9uCAA8AQAYSGFzaCB2ZXJpZmljYXRpb24gZmFpbGVkCgA5ABgJAAgAPwwAQABBAQADb3V0AQAVTGphdmEvaW8vUHJpbnRTdHJlYW07EgAAAEMMAEQARQEAF21ha2VDb25jYXRXaXRoQ29uc3RhbnRzAQAmKExqYXZhL2xhbmcvU3RyaW5nOylMamF2YS9sYW5nL1N0cmluZzsKAEcASAcASQwASgAZAQATamF2YS9pby9QcmludFN0cmVhbQEABXByaW50BwBMAQAWUmVjb3ZlcnlQYXNzd29yZEhhc2hlcgEABENvZGUBAA9MaW5lTnVtYmVyVGFibGUBAARtYWluAQAWKFtMamF2YS9sYW5nL1N0cmluZzspVgEADVN0YWNrTWFwVGFibGUHAFMBAAJbQgEACkV4Y2VwdGlvbnMHAFYBABNqYXZhL2xhbmcvRXhjZXB0aW9uAQAKU291cmNlRmlsZQEAG1JlY292ZXJ5UGFzc3dvcmRIYXNoZXIuamF2YQEAEEJvb3RzdHJhcE1ldGhvZHMPBgBbCgBcAF0HAF4MAEQAXwEAJGphdmEvbGFuZy9pbnZva2UvU3RyaW5nQ29uY2F0RmFjdG9yeQEAmChMamF2YS9sYW5nL2ludm9rZS9NZXRob2RIYW5kbGVzJExvb2t1cDtMamF2YS9sYW5nL1N0cmluZztMamF2YS9sYW5nL2ludm9rZS9NZXRob2RUeXBlO0xqYXZhL2xhbmcvU3RyaW5nO1tMamF2YS9sYW5nL09iamVjdDspTGphdmEvbGFuZy9pbnZva2UvQ2FsbFNpdGU7CABhAQAJe2JjcnlwdH0BAQAMSW5uZXJDbGFzc2VzBwBkAQAlamF2YS9sYW5nL2ludm9rZS9NZXRob2RIYW5kbGVzJExvb2t1cAcAZgEAHmphdmEvbGFuZy9pbnZva2UvTWV0aG9kSGFuZGxlcwEABkxvb2t1cAAxAEsAAgAAAAAAAgABAAUABgABAE0AAAAdAAEAAQAAAAUqtwABsQAAAAEATgAAAAYAAQAAAAYACQBPAFAAAgBNAAAArQAEAAQAAABZsgAHEEm2AA1MK76ZAAorvhBIpAANuwATWRIVtwAXv7sAGlkrsgActwAiTSsDuAAlLBAMuAAruAAxTiwtuAA1mgANuwA5WRI7twA9v7IAPi26AEIAALYARrEAAAACAE4AAAAqAAoAAAAIAAkACQAVAAoAHwAMACsADQAwAA4AOgAPAEIAEABMABIAWAATAFEAAAASAAP8ABUHAFIJ/QAsBwAaBwAaAFQAAAAEAAEAVQADAFcAAAACAFgAWQAAAAgAAQBaAAEAYABiAAAACgABAGMAZQBnABk='


def application_hash(password, backend='nammashg-prod-backend-1'):
    inspect = subprocess.run(['docker', 'inspect', '--format', '{{.Image}}', backend],
                             stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=20)
    image = inspect.stdout.decode('ascii', errors='replace').strip()
    if inspect.returncode or not re.fullmatch(r'sha256:[0-9a-f]{64}', image):
        raise ValueError('Cannot identify the deployed backend image; no database changes were made')
    with tempfile.TemporaryDirectory(prefix='nammashg-recovery-') as directory:
        archive = os.path.join(directory, 'app.jar')
        copied = subprocess.run(['docker', 'cp', backend + ':/opt/shg/app.jar', archive],
                                stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=60)
        if copied.returncode:
            raise ValueError('Cannot read the deployed application archive; no database changes were made')
        with zipfile.ZipFile(archive) as application:
            entries = [name for name in application.namelist()
                       if re.fullmatch(r'BOOT-INF/lib/spring-security-crypto-[A-Za-z0-9.\-]+\.jar', name)]
            if len(entries) != 1:
                raise ValueError('Cannot identify the application bcrypt library; no database changes were made')
            with open(os.path.join(directory, 'security-crypto.jar'), 'wb') as library:
                library.write(application.read(entries[0]))
        os.remove(archive)
        with open(os.path.join(directory, 'RecoveryPasswordHasher.class'), 'wb') as helper:
            helper.write(base64.b64decode(HASHER_CLASS, validate=True))
        # The files contain public code only; the unprivileged container needs read access.
        os.chmod(directory, 0o755)
        for name in ('security-crypto.jar', 'RecoveryPasswordHasher.class'):
            os.chmod(os.path.join(directory, name), 0o644)
        hashed = subprocess.run([
            'docker', 'run', '--rm', '-i', '--network', 'none', '--read-only',
            '--log-driver', 'none', '--cap-drop', 'ALL', '--security-opt', 'no-new-privileges:true',
            '--user', '10001:10001', '--memory', '128m', '--cpus', '0.5',
            '-v', directory + ':/recovery:ro,Z', '--entrypoint', 'java', image,
            '-Xmx32m', '-XX:-UsePerfData', '-cp', '/recovery:/recovery/security-crypto.jar',
            'RecoveryPasswordHasher'], input=password.encode('utf-8'),
            stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=90)
        encoded = hashed.stdout.decode('ascii', errors='replace').strip()
        if hashed.returncode or not re.fullmatch(r'\{bcrypt\}\$2[aby]\$12\$[./A-Za-z0-9]{53}', encoded):
            raise ValueError('Application password hashing failed; no database changes were made')
        return encoded


def sql_literal(value):
    return "'" + value.replace("'", "''") + "'"


def recovery_sql(login, encoded, reason, operator):
    if not re.fullmatch(r'[A-Za-z0-9][A-Za-z0-9._@+\-]{2,149}', login):
        raise ValueError('Invalid login')
    if not re.fullmatch(r'\{bcrypt\}\$2[aby]\$12\$[./A-Za-z0-9]{53}', encoded):
        raise ValueError('Expected a supported bcrypt cost 12 hash')
    metadata = json.dumps({'operator': operator, 'credentialRotated': True,
                           'sessionsInvalidated': True,
                           'passwordChangeRequired': True,
                           'rolesChanged': False})
    # Database logs cannot retain this credential hash if SQL fails. Error output
    # is also withheld by the caller. All security changes and audit commit together.
    statement = """
BEGIN;
SET LOCAL standard_conforming_strings = on;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '30s';
SET LOCAL log_statement = 'none';
SET LOCAL log_min_error_statement = 'panic';
SELECT id FROM security_policy_lock WHERE id=1 FOR UPDATE;
DO $recovery$
DECLARE target users%%ROWTYPE;
BEGIN
 SELECT * INTO STRICT target FROM users WHERE login_normalized=%s FOR UPDATE;
 IF NOT target.active THEN RAISE EXCEPTION 'Inactive account requires separate reviewed activation'; END IF;
 IF NOT EXISTS (
   SELECT 1 FROM user_roles ur JOIN roles r ON r.id=ur.role_id AND r.enabled
   JOIN role_permissions rp ON rp.role_id=r.id AND rp.permission_code='ROLE_MANAGE'
   JOIN user_organization_assignments s ON s.user_role_id=ur.id
   WHERE ur.user_id=target.id AND ur.revoked_at IS NULL
     AND ur.valid_from<=CURRENT_TIMESTAMP AND (ur.valid_to IS NULL OR ur.valid_to>CURRENT_TIMESTAMP)
     AND s.valid_from<=CURRENT_TIMESTAMP AND (s.valid_to IS NULL OR s.valid_to>CURRENT_TIMESTAMP)
 ) THEN RAISE EXCEPTION 'Target is not an effective organization administrator'; END IF;
 UPDATE users SET password_hash=%s, must_change_password=TRUE,
   authorization_version=authorization_version+1, version=version+1 WHERE id=target.id;
 INSERT INTO audit_logs(id,actor_id,action,entity_type,entity_id,reason,role_snapshot,scope_snapshot,safe_changes)
 VALUES (%s::uuid,NULL,'ADMIN_OPERATOR_RECOVERY','USER',target.id,%s,
   COALESCE((SELECT jsonb_agg(jsonb_build_object('roleId',ur.role_id)) FROM user_roles ur
     WHERE ur.user_id=target.id AND ur.revoked_at IS NULL),'[]'::jsonb),
   '{"operatorChannel":"local-vps-docker"}'::jsonb,%s::jsonb || jsonb_build_object(
     'beforeVersion',target.version,'beforeAuthorizationVersion',target.authorization_version,
     'beforePasswordChangeRequired',target.must_change_password));
END $recovery$;
COMMIT;
""" % (sql_literal(login.lower()), sql_literal(encoded), sql_literal(str(uuid.uuid4())),
       sql_literal(reason), sql_literal(metadata))
    # A reason is free text; never let it terminate the enclosing DO block.
    delimiter = '$recovery_' + uuid.uuid4().hex + '$'
    return statement.replace('DO $recovery$', 'DO ' + delimiter, 1).rsplit('END $recovery$;', 1)[0] + 'END ' + delimiter + ';\nCOMMIT;\n'


def main():
    if not sys.stdin.isatty():
        raise ValueError('Run interactively from the VPS terminal, not a pipeline')
    login = input('Existing Admin login [shg-admin]: ').strip() or 'shg-admin'
    reason = input('Recovery reason (no secrets): ').strip()
    if not reason or len(reason) > 1000:
        raise ValueError('A non-secret recovery reason of 1 to 1000 characters is required')
    password = getpass.getpass('NEW temporary password (not displayed): ')
    confirmation = getpass.getpass('Repeat NEW temporary password: ')
    if password != confirmation:
        raise ValueError('Passwords do not match; no changes were made')
    if not password.strip() or len(password) < 12 or len(password.encode('utf-8')) > 72:
        raise ValueError('Use at least 12 characters and at most 72 UTF-8 bytes')
    print('Generating the password hash with the deployed application library in an isolated container...')
    encoded = application_hash(password)
    script = recovery_sql(login, encoded, reason, getpass.getuser())
    print('This resets only the existing active Admin credential and appends an operator audit entry.')
    print('Roles and financial records are unchanged. Existing sessions/reset grants become invalid.')
    if input('Type RECOVER to proceed: ') != 'RECOVER':
        print('Cancelled. No changes made.')
        return 1
    result = subprocess.run(['docker', 'exec', '-i', 'nammashg-prod-db-1',
                             'psql', '-X', '-U', 'postgres', '-d', 'shg',
                             '-v', 'ON_ERROR_STOP=1', '-q'],
                            input=script.encode('utf-8'), stdout=subprocess.PIPE,
                            stderr=subprocess.PIPE, timeout=45)
    if result.returncode:
        print('Recovery was not confirmed. Check the account and operator audit before retrying.')
        print('Check Docker access, database availability and active Admin assignments.')
        return 1
    print('Admin credential recovered. No application restart is required.')
    print('Sign in using the NEW temporary password, then complete Change password.')
    print('Use fresh browser sessions. Do not reuse a password shared in chat.')
    return 0


if __name__ == '__main__':
    try:
        sys.exit(main())
    except ValueError as error:
        print(str(error))
        sys.exit(1)
    except (ImportError, OSError, subprocess.TimeoutExpired, zipfile.BadZipFile):
        # Exception text could contain SQL from subprocess arguments; emit no details.
        print('Recovery was not confirmed. No secret output was printed. Check prerequisites and account audit.')
        sys.exit(1)
