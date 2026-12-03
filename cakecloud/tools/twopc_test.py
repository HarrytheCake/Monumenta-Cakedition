"""CakeCloud two-PC test (design C7): one local test server, two "PCs" = two dev-client run folders, each with its own
scratch Cake folder (so its own device id, its own CakeConfighub profiles) and its own CakeCloud folder.

usage (from anywhere):  python cakecloud/tools/twopc_test.py [--scratch=DIR] [--keep]

  1. builds the server jar, the mod and CakeConfighub's real Fabric 1.20.4 mod from confighub-api's git ref (Gradle,
     JDK 25; the dev client gets it as run/mods/cakeconfighub-dev.jar),
  2. starts the server: 127.0.0.1, a free port, data in <scratch>/server-data, one account + two pairing codes,
  3. runs three dev clients one after another (Fabric 1.20.4, tools/multiloader/smoke.py, quick play in the smoke world):
       pcA  : makes profile Main, pairs (screen), changes minecraft:fov, Sync now on the screen
       pcB  : makes its own Main (own device-only value, own minecraft:guiScale = 2 change), pairs, /cakecloud sync;
              joins Main in CakeConfighub, a third "PC" sets minecraft:fov = 100 on the server, /cakecloud sync,
              CakeConfighub's tick takes requestPull() and applies FOV 100 live
       pcA2 : A again (still paired), presses "Sync now" on CakeConfighub's real Shared settings page
     each run's in-game checks log PASS/FAIL ("cakecloud self-test done: PASS"),
  4. checks the files afterwards (both profiles have both changes, each keeps only its own device section, the server's
     copy has no device-only values and no device id, the token is stored only as a hash),
  5. stops the server, puts the run folder back.

Never touches the real %APPDATA%/.cake: every Cake and CakeCloud folder is under <scratch> (default: the system temp
dir's cakecloud-twopc; the path must have no spaces, the kit splits JVM args on spaces). Dev clients take turns through
the lock dir F:/cake-worktrees/.devclient.lock (made before a client starts, removed after, also on failure).
Exit code 0 = every check PASS.
"""
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import time
from pathlib import Path

HERE = Path(__file__).resolve().parent
MOD = HERE.parent                      # cakecloud/
REPO = MOD.parent                      # the Cakedition folder (tools/multiloader/smoke.py, docs/multiloader/smoke-world)
RUN = MOD / '1.20.4' / 'fabric' / 'run'
LOCK = Path('F:/cake-worktrees/.devclient.lock')
JDK25 = r'C:\Program Files\Java\jdk-25.0.4'
DONE = 'cakecloud self-test done'

results = []


def check(ok, what):
    results.append((ok, what))
    print(('PASS ' if ok else 'FAIL ') + what, flush=True)


def gradle(*tasks):
    env = dict(os.environ, JAVA_HOME=os.environ.get('CAKE_GRADLE_JAVA', JDK25))
    r = subprocess.run([str(MOD / 'gradlew.bat'), *tasks, '-Pcake.versions=1.20.4', '--console=plain', '-q'], cwd=MOD, env=env)
    if r.returncode != 0:
        sys.exit('gradle ' + ' '.join(tasks) + ' failed')


def take_lock(who):
    while True:
        try:
            LOCK.mkdir()
            (LOCK / 'owner').write_text(f'{who} {time.ctime()}\n', encoding='utf-8')
            return
        except FileExistsError:
            owner = (LOCK / 'owner').read_text(encoding='utf-8', errors='replace').strip() if (LOCK / 'owner').exists() else '?'
            print(f'waiting for the dev-client lock ({owner}) ...', flush=True)
            time.sleep(30)


def drop_lock():
    try:
        for f in LOCK.iterdir():
            f.unlink()
        LOCK.rmdir()
    except FileNotFoundError:
        pass


def run_client(mode, cake, cloud, server, code, run_store):
    """One dev client in its own run folder (moved into place for the run, moved back after)."""
    if run_store.exists():
        shutil.move(str(run_store), str(RUN))
    jvm = [f'-Dcakecloud.selftest={mode}', f'-Dcakeconfighub.sharedDir={cake}', f'-Dcakecloud.dir={cloud}',
           f'-Dcakecloud.testserver={server}']
    if code:
        jvm.append(f'-Dcakecloud.testcode={code}')
    cmd = [sys.executable, str(REPO / 'tools' / 'multiloader' / 'smoke.py'), str(MOD), '1.20.4', 'fabric',
           '--world=' + str(REPO / 'docs' / 'multiloader' / 'smoke-world'), '--done=' + DONE, '--timeout=600', '--linger=3']
    cmd += ['--jvm=' + j for j in jvm]
    take_lock(f'cakecloud two-PC test ({mode})')
    try:
        print(f'== dev client {mode}', flush=True)
        r = subprocess.run(cmd, cwd=REPO)
        log = RUN / 'logs' / 'latest.log'
        text = log.read_text(encoding='utf-8', errors='replace') if log.exists() else ''
        (run_store.parent / f'{mode}.log').write_text(text, encoding='utf-8')
        for line in text.splitlines():
            if 'cakecloud self-test:' in line and (line.endswith(' PASS') or line.endswith(' FAIL')):
                print('   ', line.split('cakecloud self-test: ', 1)[1])
        fails = [l for l in text.splitlines() if 'cakecloud self-test:' in l and l.endswith(' FAIL')]
        check(f'{DONE}: PASS' in text and not fails, f'{mode}: in-game self-test (smoke exit {r.returncode}, {len(fails)} FAIL)')
    finally:
        drop_lock()
        if RUN.exists():
            shutil.move(str(RUN), str(run_store))


def profile_text(cake):
    f = Path(cake) / 'confighub' / 'profiles' / 'Main.json5'
    return f.read_text(encoding='utf-8') if f.exists() else ''


def value(text, sid):
    m = re.search(r'"' + re.escape(sid) + r'": \{ type: "number", value: ([0-9.]+)', text)
    return float(m.group(1)) if m else None


def device_ids(text):
    m = re.search(r'\n  device: \{\n(.*?)\n  \},\n', text, re.S)
    return re.findall(r'^    "([^"]+)": \{', m.group(1), re.M) if m else []


def device_id(cake):
    t = (Path(cake) / 'device.json5').read_text(encoding='utf-8')
    return re.search(r'id: "([^"]+)"', t).group(1)


def main():
    keep = '--keep' in sys.argv
    scratch = Path(next((a.split('=', 1)[1] for a in sys.argv[1:] if a.startswith('--scratch=')),
                        Path(tempfile.gettempdir()) / 'cakecloud-twopc')).resolve()
    if ' ' in str(scratch):
        sys.exit(f'the scratch folder must have no spaces (JVM args are split on spaces): {scratch}')
    appdata = os.environ.get('APPDATA', '')
    if appdata and str(scratch).lower().startswith(str(Path(appdata) / '.cake').lower()):
        sys.exit('never the real .cake')
    shutil.rmtree(scratch, ignore_errors=True)
    scratch.mkdir(parents=True)
    pc = {n: {'cake': scratch / n / 'cake', 'cloud': scratch / n / 'cloud', 'run': scratch / n / 'run'} for n in ('A', 'B')}

    print('== building the server and the mod', flush=True)
    gradle(':server:jar', ':1.20.4:fabric:classes', ':confighub-api:buildConfighubMod')
    jar = next((MOD / 'server' / 'build' / 'libs').glob('cakecloud-server-*.jar'))

    orig = scratch / 'run-original'
    if RUN.exists():
        shutil.move(str(RUN), str(orig))
    server = None
    try:
        port_file, codes_file = scratch / 'port.txt', scratch / 'codes.txt'
        java = str(Path(os.environ.get('CAKE_GRADLE_JAVA', JDK25)) / 'bin' / 'java.exe')
        server = subprocess.Popen([java, '-jar', str(jar), '--port', '0', '--port-file', str(port_file), '--data', str(scratch / 'server-data'),
                                   '--pair', 'Two PC test:2', '--codes-file', str(codes_file), '--no-console'],
                                  stdout=open(scratch / 'server.log', 'w', encoding='utf-8'), stderr=subprocess.STDOUT)
        for _ in range(100):
            if codes_file.exists() and port_file.exists():
                break
            time.sleep(0.2)
        codes = codes_file.read_text(encoding='utf-8').split()
        url = f'http://127.0.0.1:{port_file.read_text(encoding="utf-8").strip()}'
        check(len(codes) == 2, f'server up at {url} with an account and two pairing codes')
        check('127.0.0.1' in (scratch / 'server.log').read_text(encoding='utf-8'), 'the server listens on 127.0.0.1')

        run_client('pcA', pc['A']['cake'], pc['A']['cloud'], url, codes[0], pc['A']['run'])
        run_client('pcB', pc['B']['cake'], pc['B']['cloud'], url, codes[1], pc['B']['run'])
        run_client('pcA2', pc['A']['cake'], pc['A']['cloud'], url, '', pc['A']['run'])

        # ---- the files afterwards ----
        ta, tb = profile_text(pc['A']['cake']), profile_text(pc['B']['cake'])
        da, db = device_id(pc['A']['cake']), device_id(pc['B']['cake'])
        check(da != db, f'two device ids ({da[:8]}…, {db[:8]}…)')
        for name, t in (('A', ta), ('B', tb)):
            check(value(t, 'minecraft:fov') == 100.0, f'{name}: minecraft:fov = 100 (95 from A, then 100 from a third PC)')
            check(value(t, 'minecraft:guiScale') == 2.0, f'{name}: minecraft:guiScale = 2 (changed on B)')
            check('minecraft:renderDistance' not in t.split('\n  device: {')[0], f'{name}: render distance is no shared setting')
        check(device_ids(ta) == [da], f'A keeps only its own device section: {device_ids(ta)}')
        check(device_ids(tb) == [db], f'B keeps only its own device section: {device_ids(tb)}')
        check(value(ta.split('\n  device: {')[1], 'minecraft:renderDistance') == 10.0, "A's device-only render distance is still 10")
        opts_b = pc['B']['run'] / 'options.txt'
        fov_b = next((l.split(':', 1)[1] for l in (opts_b.read_text(encoding='utf-8').splitlines() if opts_b.exists() else [])
                      if l.startswith('fov:')), None)
        check(fov_b is not None and abs(float(fov_b) - 0.75) < 1e-6, f"B's options.txt has FOV 100 (fov:0.75), applied by CakeConfighub: fov:{fov_b}")
        check(value(tb.split('\n  device: {')[1], 'minecraft:renderDistance') == 6.0, "B's device-only render distance is still 6")
        docs = list((scratch / 'server-data' / 'docs').rglob('*.json'))
        check(len(docs) == 1, f'the server keeps one document ({len(docs)})')
        body = json.loads(docs[0].read_text(encoding='utf-8')) if docs else {}
        raw = docs[0].read_text(encoding='utf-8') if docs else ''
        check('device' not in body.get('body', {}), "the server's copy has no device-only values")
        check(da not in raw and db not in raw, "the server's copy has no device id")
        accounts = (scratch / 'server-data' / 'accounts.json').read_text(encoding='utf-8')
        tokens = [json.loads((pc[n]['cloud'] / 'client.json').read_text(encoding='utf-8'))['token'] for n in ('A', 'B')]
        check(all(t and t not in accounts for t in tokens), 'the server stores only token hashes')
        check(not (pc['A']['cake'] / 'cloud').exists(), 'CakeCloud wrote nothing into the Cake folder but through -Dcakecloud.dir')
    finally:
        if server:
            server.terminate()
            try:
                server.wait(10)
            except subprocess.TimeoutExpired:
                server.kill()
            print('server stopped', flush=True)
        if RUN.exists():
            shutil.move(str(RUN), str(scratch / 'run-left'))
        if orig.exists():
            shutil.move(str(orig), str(RUN))
    fails = [w for ok, w in results if not ok]
    print(f'== two-PC test: {len(results) - len(fails)} PASS, {len(fails)} FAIL; files in {scratch}')
    if not keep and not fails:
        for n in ('A', 'B'):
            shutil.rmtree(pc[n]['run'], ignore_errors=True)  # the run folders are big; logs and profiles stay
    return 0 if not fails else 1


if __name__ == '__main__':
    sys.exit(main())
