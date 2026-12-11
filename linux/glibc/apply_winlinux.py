# Applies the winlinux layer to a glibc source tree. Usage: apply_winlinux.py <glibc src>
import os, shutil, sys

src = sys.argv[1]
here = os.path.dirname(os.path.abspath(__file__))
a64 = os.path.join(src, 'sysdeps/unix/sysv/linux/aarch64')

shutil.copy(os.path.join(here, 'winlinux.h'), os.path.join(a64, 'winlinux.h'))
shutil.copy(os.path.join(here, 'execve.c'), os.path.join(a64, 'execve.c'))
shutil.copy(os.path.join(here, 'syscall.c'), os.path.join(a64, 'syscall.c'))
if os.path.exists(os.path.join(a64, 'syscall.S')):
    os.remove(os.path.join(a64, 'syscall.S'))

p = os.path.join(a64, 'sysdep.h')
s = open(p).read()
old = ("# undef INTERNAL_SYSCALL_NCS\n"
       "# define INTERNAL_SYSCALL_NCS(number, nr, args...)\t\\\n"
       "\tINTERNAL_SYSCALL_RAW (number, nr, args)\n")
new = old + ("\n# include <winlinux.h>\n"
             "# undef INTERNAL_SYSCALL\n"
             "# define INTERNAL_SYSCALL(name, nr, args...)\t\t\t\\\n"
             "\t__WL_SYSCALL (SYS_ify (name), nr, args)\n"
             "# undef INTERNAL_SYSCALL_NCS\n"
             "# define INTERNAL_SYSCALL_NCS(number, nr, args...)\t\\\n"
             "\t__WL_SYSCALL (number, nr, args)\n")
if '<winlinux.h>' not in s:
    assert s.count(old) == 1
    s = s.replace(old, new)
    open(p, 'w').write(s)

p = os.path.join(src, 'nptl/cancellation.c')
s = open(p).read()
old_head = "long int\n__internal_syscall_cancel (__syscall_arg_t a1, __syscall_arg_t a2,"
wrapper = """
long int
__internal_syscall_cancel (__syscall_arg_t a1, __syscall_arg_t a2,
			   __syscall_arg_t a3, __syscall_arg_t a4,
			   __syscall_arg_t a5, __syscall_arg_t a6,
			   __SYSCALL_CANCEL7_ARG_DEF
			   __syscall_arg_t nr)
{
  if (!__wl_hooked (nr))
    return __wl_internal_syscall_cancel (a1, a2, a3, a4, a5, a6,
					 __SYSCALL_CANCEL7_ARG nr);
  struct wl_bufs b;
  long a[6] = { a1, a2, a3, a4, a5, a6 };
  long res;
  nr = __wl_remap (nr, a);
  if (__wl_pre (nr, a, &b, &res))
    return res;
  if (__wl_creates (nr, a))
    return __wl_post (nr, a, __wl_open_new (a));
  return __wl_post (nr, a, __wl_internal_syscall_cancel (a[0], a[1], a[2], a[3], a[4], a[5],
							  __SYSCALL_CANCEL7_ARG nr));
}
"""
if '__wl_internal_syscall_cancel' not in s:
    assert s.count(old_head) == 1
    s = s.replace(old_head, "static long int\n__wl_internal_syscall_cancel (__syscall_arg_t a1, __syscall_arg_t a2,")
    marker = "/* Called by __syscall_cancel_arch or function above start the thread"
    assert s.count(marker) == 1
    s = s.replace(marker, wrapper.lstrip('\n') + "\n" + marker)
    open(p, 'w').write(s)
if '__wl_remap' not in s:
    old_call = "  long res;\n  if (__wl_pre (nr, a, &b, &res))"
    assert s.count(old_call) == 1
    s = s.replace(old_call, "  long res;\n  nr = __wl_remap (nr, a);\n  if (__wl_pre (nr, a, &b, &res))")
    open(p, 'w').write(s)

# the virtual credentials execve passed on are read where libc first sees the environment
p = os.path.join(src, 'csu/init-first.c')
s = open(p).read()
if '__wl_cred_init' not in s:
    old = "  __environ = envp;\n"
    assert s.count(old) == 1
    s = s.replace(old, old + "  __wl_cred_init (envp);\n")
    open(p, 'w').write(s)

# a forked child of a process with published credentials publishes them under its own pid
p = os.path.join(src, 'posix/fork.c')
s = open(p).read()
if '__wl_reg_fork_child' not in s:
    old = "  if (pid == 0)\n    {\n      fork_system_setup ();\n"
    assert s.count(old) == 1
    s = s.replace(old, old + "      __wl_reg_fork_child ();\n")
    head = "pid_t\n__libc_fork (void)"
    assert s.count(head) == 1
    s = s.replace(head, "extern void __wl_reg_fork_child (void) attribute_hidden;\n\n" + head)
    open(p, 'w').write(s)

# (file, includes, prototype, body, aliases)
stubs = [
    ('chdir', '<unistd.h>', 'int __chdir (const char *path)', 'INLINE_SYSCALL_CALL (chdir, path)',
     ['hidden_def (__chdir)', 'weak_alias (__chdir, chdir)', 'hidden_weak (chdir)']),
    ('chroot', '<unistd.h>', 'int chroot (const char *path)', 'INLINE_SYSCALL_CALL (chroot, path)',
     ['hidden_def (chroot)']),
    ('fchownat', '<unistd.h>\n#include <fcntl.h>', 'int fchownat (int fd, const char *file, uid_t owner, gid_t group, int flag)',
     'INLINE_SYSCALL_CALL (fchownat, fd, file, owner, group, flag)', ['hidden_def (fchownat)']),
    ('fchmod', '<sys/stat.h>', 'int __fchmod (int fd, mode_t mode)', 'INLINE_SYSCALL_CALL (fchmod, fd, mode)',
     ['hidden_def (__fchmod)', 'weak_alias (__fchmod, fchmod)', 'hidden_weak (fchmod)']),
    ('fchown', '<unistd.h>', 'int __fchown (int fd, uid_t owner, gid_t group)', 'INLINE_SYSCALL_CALL (fchown, fd, owner, group)',
     ['hidden_def (__fchown)', 'weak_alias (__fchown, fchown)', 'hidden_weak (fchown)']),
    ('linkat', '<unistd.h>', 'int linkat (int fromfd, const char *from, int tofd, const char *to, int flags)',
     'INLINE_SYSCALL_CALL (linkat, fromfd, from, tofd, to, flags)', ['hidden_def (linkat)']),
    ('mkdirat', '<sys/stat.h>', 'int mkdirat (int fd, const char *path, mode_t mode)',
     'INLINE_SYSCALL_CALL (mkdirat, fd, path, mode)', ['hidden_def (mkdirat)']),
    ('readlinkat', '<unistd.h>', 'ssize_t readlinkat (int fd, const char *path, char *buf, size_t len)',
     'INLINE_SYSCALL_CALL (readlinkat, fd, path, buf, len)', ['hidden_def (readlinkat)']),
    ('symlinkat', '<unistd.h>', 'int symlinkat (const char *from, int tofd, const char *to)',
     'INLINE_SYSCALL_CALL (symlinkat, from, tofd, to)', ['hidden_def (symlinkat)']),
    ('unlinkat', '<unistd.h>', 'int unlinkat (int fd, const char *file, int flag)',
     'INLINE_SYSCALL_CALL (unlinkat, fd, file, flag)', ['hidden_def (unlinkat)']),
    ('inotify_add_watch', '<sys/inotify.h>', 'int inotify_add_watch (int fd, const char *pathname, uint32_t mask)',
     'INLINE_SYSCALL_CALL (inotify_add_watch, fd, pathname, mask)', ['hidden_def (inotify_add_watch)']),
    ('getuid', '<unistd.h>', 'uid_t __getuid (void)', 'INTERNAL_SYSCALL_CALL (getuid)',
     ['hidden_def (__getuid)', 'weak_alias (__getuid, getuid)', 'hidden_weak (getuid)']),
    ('geteuid', '<unistd.h>', 'uid_t __geteuid (void)', 'INTERNAL_SYSCALL_CALL (geteuid)',
     ['hidden_def (__geteuid)', 'weak_alias (__geteuid, geteuid)', 'hidden_weak (geteuid)']),
    ('getgid', '<unistd.h>', 'gid_t __getgid (void)', 'INTERNAL_SYSCALL_CALL (getgid)',
     ['hidden_def (__getgid)', 'weak_alias (__getgid, getgid)', 'hidden_weak (getgid)']),
    ('getegid', '<unistd.h>', 'gid_t __getegid (void)', 'INTERNAL_SYSCALL_CALL (getegid)',
     ['hidden_def (__getegid)', 'weak_alias (__getegid, getegid)', 'hidden_weak (getegid)']),
    ('getgroups', '<unistd.h>', 'int __getgroups (int size, gid_t *list)', 'INLINE_SYSCALL_CALL (getgroups, size, list)',
     ['hidden_def (__getgroups)', 'weak_alias (__getgroups, getgroups)', 'hidden_weak (getgroups)']),
    ('getresuid', '<unistd.h>', 'int getresuid (uid_t *r, uid_t *e, uid_t *s)', 'INLINE_SYSCALL_CALL (getresuid, r, e, s)',
     ['hidden_def (getresuid)']),
    ('getresgid', '<unistd.h>', 'int getresgid (gid_t *r, gid_t *e, gid_t *s)', 'INLINE_SYSCALL_CALL (getresgid, r, e, s)',
     ['hidden_def (getresgid)']),
    ('capget', '<unistd.h>', 'int capget (void *header, void *data)', 'INLINE_SYSCALL_CALL (capget, header, data)',
     ['hidden_def (capget)']),
    ('capset', '<unistd.h>', 'int capset (void *header, const void *data)', 'INLINE_SYSCALL_CALL (capset, header, data)',
     ['hidden_def (capset)']),
    ('setfsuid', '<sys/fsuid.h>', 'int setfsuid (uid_t uid)', 'INTERNAL_SYSCALL_CALL (setfsuid, uid)', ['hidden_def (setfsuid)']),
    ('setfsgid', '<sys/fsuid.h>', 'int setfsgid (gid_t gid)', 'INTERNAL_SYSCALL_CALL (setfsgid, gid)', ['hidden_def (setfsgid)']),
]
for name, sig in [('getxattr', 'const char *path, const char *name, void *value, size_t size'),
                  ('lgetxattr', 'const char *path, const char *name, void *value, size_t size')]:
    stubs.append((name, '<sys/xattr.h>', 'ssize_t %s (%s)' % (name, sig),
                  'INLINE_SYSCALL_CALL (%s, path, name, value, size)' % name, ['hidden_def (%s)' % name]))
for name in ['setxattr', 'lsetxattr']:
    stubs.append((name, '<sys/xattr.h>', 'int %s (const char *path, const char *name, const void *value, size_t size, int flags)' % name,
                  'INLINE_SYSCALL_CALL (%s, path, name, value, size, flags)' % name, ['hidden_def (%s)' % name]))
for name in ['listxattr', 'llistxattr']:
    stubs.append((name, '<sys/xattr.h>', 'ssize_t %s (const char *path, char *list, size_t size)' % name,
                  'INLINE_SYSCALL_CALL (%s, path, list, size)' % name, ['hidden_def (%s)' % name]))
stubs.append(('flistxattr', '<sys/xattr.h>', 'ssize_t flistxattr (int fd, char *list, size_t size)',
              'INLINE_SYSCALL_CALL (flistxattr, fd, list, size)', ['hidden_def (flistxattr)']))
for name in ['removexattr', 'lremovexattr']:
    stubs.append((name, '<sys/xattr.h>', 'int %s (const char *path, const char *name)' % name,
                  'INLINE_SYSCALL_CALL (%s, path, name)' % name, ['hidden_def (%s)' % name]))

p = os.path.join(src, 'elf/libc_early_init.c')
s = open(p).read()
if '__wl_sigsys' not in s:
    head = '#ifdef SHARED\n_Bool __libc_initial;\n#endif\n'
    handler = ('\n#include <errno.h>\n#include <signal.h>\n#include <sys/ucontext.h>\n#include <sysdep.h>\n\n'
               'extern long __wl_sigsys_action[4] attribute_hidden;\n'
               'extern int __wl_sigsys_installed attribute_hidden;\n\n'
               '/* System calls the Android app seccomp policy traps (no trap data) fail with ENOSYS instead of killing the\n'
               '   process; other SIGSYS signals, such as the traps of the program\'s own filters, get the program\'s action.  */\n'
               'static void\n__wl_sigsys (int sig, siginfo_t *info, void *ctx)\n{\n'
               '  long handler = __wl_sigsys_action[0], flags = __wl_sigsys_action[1];\n\n'
               '  if (info->si_code == 1 /* SYS_SECCOMP */ && info->si_errno == 0)\n'
               '    {\n'
               '      ((ucontext_t *) ctx)->uc_mcontext.regs[0] = -ENOSYS;\n'
               '      return;\n'
               '    }\n'
               '  if (handler == (long) SIG_IGN)\n'
               '    return;\n'
               '  if (handler == (long) SIG_DFL)\n'
               '    {\n'
               '      struct sigaction sa = { .sa_handler = SIG_DFL };\n'
               '      __wl_sigsys_installed = 0;\n'
               '      __libc_sigaction (SIGSYS, &sa, NULL);\n'
               '      INTERNAL_SYSCALL_CALL (kill, INTERNAL_SYSCALL_CALL (getpid), SIGSYS);\n'
               '      return;\n'
               '    }\n'
               '  if (flags & SA_RESETHAND)\n'
               '    __wl_sigsys_action[0] = (long) SIG_DFL;\n'
               '  if (flags & SA_SIGINFO)\n'
               '    ((void (*) (int, siginfo_t *, void *)) handler) (sig, info, ctx);\n'
               '  else\n'
               '    ((void (*) (int)) handler) (sig);\n}\n')
    init_old = '  /* Initialize ctype data.  */\n  __ctype_init ();\n'
    init_new = init_old + ('\n  if (initial)\n    {\n'
                           '      struct sigaction sa = { .sa_sigaction = __wl_sigsys, .sa_flags = SA_SIGINFO };\n'
                           '      __libc_sigaction (SIGSYS, &sa, NULL);\n      __wl_sigsys_installed = 1;\n    }\n')
    assert s.count(head) == 1 and s.count(init_old) == 1
    s = s.replace(head, head + handler).replace(init_old, init_new)
    open(p, 'w').write(s)

# programs call ioctl directly: the generic C version goes through the translation, the assembly one does not
p = os.path.join(src, 'sysdeps/unix/sysv/linux/aarch64/ioctl.S')
if os.path.exists(p):
    os.remove(p)

# prctl takes variable arguments, so its C version is written out here
c_versions = [st[0] for st in stubs] + ['prctl']

# EXTRA syscalls are only built from the generated stub list, which leaves out those with a C file
extra = []
for lst in ('sysdeps/unix/syscalls.list', 'sysdeps/unix/sysv/linux/syscalls.list',
            'sysdeps/unix/sysv/linux/aarch64/syscalls.list'):
    path = os.path.join(src, lst)
    if os.path.exists(path):
        for line in open(path):
            f = line.split()
            if len(f) > 1 and f[1] == 'EXTRA' and f[0] in c_versions and f[0] not in extra:
                extra.append(f[0])
p = os.path.join(a64, 'Makefile')
s = open(p).read()
missing = [n for n in extra if ('sysdep_routines += %s\n' % n) not in s]
if missing:
    s += '\nifeq ($(subdir),misc)\n' + ''.join('sysdep_routines += %s\n' % n for n in missing) + 'endif\n'
    open(p, 'w').write(s)

import re
protos = set()
for dirpath, dirs, files in os.walk(os.path.join(src, 'include')):
    for f in files:
        if f.endswith('.h'):
            protos.update(re.findall(r'hidden_proto \((\w+)', open(os.path.join(dirpath, f), errors='replace').read()))


def fix_aliases(aliases):
    """hidden_def/hidden_weak only for names the internal headers declare with hidden_proto"""
    out = []
    for a in aliases:
        m = re.match(r'(hidden_def|hidden_weak) \((\w+)\)', a)
        if m is None:
            out.append(a)
        elif m.group(2) in protos:
            out.append('libc_%s (%s)' % (m.group(1), m.group(2)))
    return out


for name, inc, proto, body, aliases in stubs:
    text = ('#include <errno.h>\n#include %s\n#include <sysdep.h>\n\n%s\n{\n  return %s;\n}\n%s\n'
            % (inc, proto, body, '\n'.join(fix_aliases(aliases))))
    open(os.path.join(a64, name + '.c'), 'w').write(text)

open(os.path.join(a64, 'prctl.c'), 'w').write(
    '#include <errno.h>\n#include <stdarg.h>\n#include <sys/prctl.h>\n#include <sysdep.h>\n\n'
    'int\n__prctl (int option, ...)\n{\n  va_list arg;\n  va_start (arg, option);\n'
    '  unsigned long int arg2 = va_arg (arg, unsigned long int);\n'
    '  unsigned long int arg3 = va_arg (arg, unsigned long int);\n'
    '  unsigned long int arg4 = va_arg (arg, unsigned long int);\n'
    '  unsigned long int arg5 = va_arg (arg, unsigned long int);\n'
    '  va_end (arg);\n'
    '  return INLINE_SYSCALL_CALL (prctl, option, arg2, arg3, arg4, arg5);\n}\n'
    + '\n'.join(fix_aliases(['hidden_def (__prctl)', 'weak_alias (__prctl, prctl)'])) + '\n')

p = os.path.join(a64, 'execve.c')
s = open(p).read()
tail = 'hidden_def (__execve)\nweak_alias (__execve, execve)\nhidden_weak (execve)\n'
if tail in s:
    s = s.replace(tail, '\n'.join(fix_aliases(['hidden_def (__execve)', 'weak_alias (__execve, execve)',
                                               'hidden_weak (execve)'])) + '\n')
    open(p, 'w').write(s)
print('applied to', src)
