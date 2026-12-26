"""compile: the generated module's sources compiled against RSProt, in a worktree of the RSProt repo.

  protmap.py compile <build> [<module dir>]     (module <build> runs it; exit 1 when the compile fails)

The worktree (re/protmap/<build>/rsprot-compile) is the revision's RSProt repo (anchors.json rsprot) at the head of
its android/<revision> branch; the module dir's .kt files (default protmap/<build>/module) are copied into
osrs-<rev>-android under net/rsprot/protocol/android/generated and `gradlew --offline compileKotlin` of that
project runs. The result and the compiler's errors (paths relative to the worktree) go to stdout and are returned.
"""
import glob
import os
import shutil
import subprocess


def run(rsprot_root, rev, work, module):
    wt = os.path.join(work, 'rsprot-compile')
    ref = 'android/%s' % rev
    if not os.path.isdir(wt):
        subprocess.run(['git', '-C', rsprot_root, 'worktree', 'add', '--detach', wt, ref], check=True,
                       capture_output=True)
    subprocess.run(['git', '-C', wt, 'checkout', '-q', '--detach', ref], check=True, capture_output=True)
    subprocess.run(['git', '-C', wt, 'clean', '-fdq', 'protocol'], check=True, capture_output=True)
    dst = os.path.join(wt, 'protocol', 'osrs-%s' % rev, 'osrs-%s-android' % rev, 'src', 'main', 'kotlin', 'net',
                       'rsprot', 'protocol', 'android', 'generated')
    os.makedirs(dst, exist_ok=True)
    srcs = sorted(glob.glob(os.path.join(module, '*.kt')))
    for f in srcs:
        shutil.copy(f, dst)
    head = subprocess.run(['git', '-C', wt, 'rev-parse', '--short=8', 'HEAD'], capture_output=True, text=True).stdout.strip()
    task = ':protocol:osrs-%s:osrs-%s-android:compileKotlin' % (rev, rev)
    p = subprocess.run([os.path.join(wt, 'gradlew'), '--offline', '-q', '--console=plain', task], cwd=wt,
                       capture_output=True, text=True)
    errors = sorted({ln.replace('file://' + wt + '/', '').strip() for ln in (p.stdout + p.stderr).split('\n')
                     if ln.startswith('e: ')})
    ok = p.returncode == 0
    report = ['compile: %s (%d sources against RSProt %s %s, %s)' % ('ok' if ok else 'failed', len(srcs), ref, head, task)]
    report += ['  ' + e for e in errors]
    if not ok and not errors:
        report += ['  ' + ln for ln in (p.stdout + p.stderr).strip().split('\n')[-15:]]
    return ok, report
