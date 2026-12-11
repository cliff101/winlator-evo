/* Lets an unmodified distribution run inside an Android app: its root moved to WINLINUX_ROOT, a virtual root user.  */

#ifndef _WINLINUX_H
#define _WINLINUX_H 1

#ifndef __ASSEMBLER__

#include <errno.h>
#include <asm/unistd.h>

#ifndef WINLINUX_ROOT
# define WINLINUX_ROOT "/data/data/com.winlator/files/linux"
#endif
/* same length as /lib/ld-linux-aarch64.so.1 or shorter, so PT_INTERP can be rewritten in place */
#ifndef WINLINUX_SHORT_INTERP
# define WINLINUX_SHORT_INTERP "/data/data/com.winlator/i"
#endif
/* virtual owner of a file not owned by root (the app really owns every file); a file without it belongs to root */
#define WL_OWNER_XATTR "user.winlinux.owner"

#define WL_ROOT_LEN (sizeof (WINLINUX_ROOT) - 1)
#define WL_BUF (2048 + WL_ROOT_LEN)
#define WL_AT_FDCWD (-100)
#define WL_AF_UNIX 1
#define WL_AF_NETLINK 16
#define WL_NETLINK_AUDIT 9
#define WL_SOL_SOCKET 1
#define WL_SCM_CREDENTIALS 2
#define WL_O_CLOEXEC 02000000

struct wl_sockaddr_un
{
  unsigned short sun_family;
  char sun_path[108];
};

struct wl_bufs
{
  char p0[WL_BUF];
  char p1[WL_BUF];
  struct wl_sockaddr_un sa;
  long mh[7];			/* struct msghdr */
  long cm[16];			/* its control data */
};

#define WL_INLINE static inline __attribute__ ((always_inline, unused))
#define WL_NOINLINE static __attribute__ ((noinline, unused, no_stack_protector))

#define WL_RAW(nr, a0, a1, a2, a3, a4, a5) \
  INTERNAL_SYSCALL_RAW (nr, 6, a0, a1, a2, a3, a4, a5)

WL_INLINE int
__wl_hooked (long nr)
{
  switch (nr)
    {
#define WL_CASE(n) case __NR_##n:
#ifdef __NR_openat
    WL_CASE (openat)
#endif
#ifdef __NR_openat2
    WL_CASE (openat2)
#endif
#ifdef __NR_faccessat
    WL_CASE (faccessat)
#endif
#ifdef __NR_faccessat2
    WL_CASE (faccessat2)
#endif
#ifdef __NR_fchmodat
    WL_CASE (fchmodat) WL_CASE (fchmod)
#endif
#ifdef __NR_fchmodat2
    WL_CASE (fchmodat2)
#endif
#ifdef __NR_fchownat
    WL_CASE (fchownat)
#endif
#ifdef __NR_fchown
    WL_CASE (fchown)
#endif
#ifdef __NR_mkdirat
    WL_CASE (mkdirat)
#endif
#ifdef __NR_mknodat
    WL_CASE (mknodat)
#endif
#ifdef __NR_unlinkat
    WL_CASE (unlinkat)
#endif
#ifdef __NR_renameat
    WL_CASE (renameat)
#endif
#ifdef __NR_renameat2
    WL_CASE (renameat2)
#endif
#ifdef __NR_linkat
    WL_CASE (linkat)
#endif
#ifdef __NR_symlinkat
    WL_CASE (symlinkat)
#endif
#ifdef __NR_readlinkat
    WL_CASE (readlinkat)
#endif
#ifdef __NR_newfstatat
    WL_CASE (newfstatat)
#endif
#ifdef __NR_fstat
    WL_CASE (fstat)
#endif
#ifdef __NR_statx
    WL_CASE (statx)
#endif
#ifdef __NR_utimensat
    WL_CASE (utimensat)
#endif
#ifdef __NR_chdir
    WL_CASE (chdir)
#endif
#ifdef __NR_chroot
    WL_CASE (chroot)
#endif
#ifdef __NR_statfs
    WL_CASE (statfs)
#endif
#ifdef __NR_truncate
    WL_CASE (truncate)
#endif
#ifdef __NR_getxattr
    WL_CASE (getxattr) WL_CASE (lgetxattr) WL_CASE (setxattr) WL_CASE (lsetxattr)
    WL_CASE (listxattr) WL_CASE (llistxattr) WL_CASE (removexattr) WL_CASE (lremovexattr)
    WL_CASE (flistxattr)
#endif
#ifdef __NR_inotify_add_watch
    WL_CASE (inotify_add_watch)
#endif
#ifdef __NR_execve
    WL_CASE (execve)
#endif
#ifdef __NR_execveat
    WL_CASE (execveat)
#endif
#ifdef __NR_getcwd
    WL_CASE (getcwd)
#endif
#ifdef __NR_bind
    WL_CASE (bind) WL_CASE (connect) WL_CASE (sendto) WL_CASE (socket) WL_CASE (accept) WL_CASE (getsockopt)
    WL_CASE (sendmsg) WL_CASE (recvmsg) WL_CASE (getsockname) WL_CASE (getpeername) WL_CASE (recvfrom)
#endif
    WL_CASE (close) WL_CASE (lseek) WL_CASE (write) WL_CASE (writev)
#ifdef __NR_ioctl
    WL_CASE (ioctl)
#endif
#if defined __NR_prctl && IS_IN (libc)
    WL_CASE (prctl)
#endif
#if IS_IN (libc)
    WL_CASE (rt_sigaction)
#endif
#ifdef __NR_name_to_handle_at
    WL_CASE (name_to_handle_at)
#endif
    /* trapped by the app seccomp policy */
    WL_CASE (set_robust_list) WL_CASE (rseq) WL_CASE (pkey_alloc) WL_CASE (mount) WL_CASE (umount2)
#ifdef __NR_map_shadow_stack
    WL_CASE (map_shadow_stack)
#endif
#ifdef __NR_futex_waitv
    WL_CASE (futex_waitv)
#endif
    WL_CASE (getuid) WL_CASE (geteuid) WL_CASE (getgid) WL_CASE (getegid)
    WL_CASE (getresuid) WL_CASE (getresgid) WL_CASE (getgroups)
    WL_CASE (setuid) WL_CASE (setgid) WL_CASE (setreuid) WL_CASE (setregid)
    WL_CASE (setresuid) WL_CASE (setresgid) WL_CASE (setgroups)
    WL_CASE (setfsuid) WL_CASE (setfsgid) WL_CASE (capget) WL_CASE (capset)
#undef WL_CASE
      return 1;
    default:
      return 0;
    }
}

WL_INLINE long
__wl_len (const char *s)
{
  long n = 0;
  while (s[n] != '\0')
    n++;
  return n;
}

WL_INLINE int
__wl_prefix (const char *s, const char *pre, long n)
{
  for (long i = 0; i < n; i++)
    if (s[i] != pre[i])
      return 0;
  return s[n] == '/' || s[n] == '\0';
}

WL_INLINE void
__wl_copy (char *d, const char *s, long n)
{
  for (long i = 0; i < n; i++)
    d[i] = s[i];
}

/* Paths of the host (and of the root itself) are used as they are.  */
WL_INLINE int
__wl_host_path (const char *p)
{
#define WL_IS(s) __wl_prefix (p, s, sizeof (s) - 1)
  if (WL_IS (WINLINUX_ROOT))
    return 1;
  if (WL_IS ("/dev/shm") || WL_IS ("/dev/input"))
    return 0;
  return WL_IS ("/proc") || WL_IS ("/sys") || WL_IS ("/dev") || WL_IS ("/data") || WL_IS ("/storage")
	 || WL_IS ("/sdcard") || WL_IS ("/system") || WL_IS ("/apex") || WL_IS ("/vendor") || WL_IS ("/odm")
	 || WL_IS ("/product") || WL_IS ("/system_ext") || WL_IS ("/linkerconfig");
#undef WL_IS
}

/* Returns the path to hand to the kernel for an absolute guest path, using BUF when it has to be rewritten.  */
WL_INLINE long
__wl_tr (long path, char *buf)
{
  const char *p = (const char *) path;
  if (p == 0 || p[0] != '/' || __wl_host_path (p))
    return path;
  long n = __wl_len (p);
  if (WL_ROOT_LEN + n + 1 > WL_BUF)
    return path;
  __wl_copy (buf, WINLINUX_ROOT, WL_ROOT_LEN);
  __wl_copy (buf + WL_ROOT_LEN, p, n + 1);
  return (long) buf;
}

/* Strips the root from a path the kernel returned.  LEN counts a trailing NUL if NUL is set.  */
WL_INLINE long
__wl_strip (char *s, long len, int nul)
{
  long body = nul ? len - 1 : len;
  if (body < (long) WL_ROOT_LEN)
    return len;
  for (long i = 0; i < (long) WL_ROOT_LEN; i++)
    if (s[i] != WINLINUX_ROOT[i])
      return len;
  if (body > (long) WL_ROOT_LEN && s[WL_ROOT_LEN] != '/')
    return len;
  if (body == (long) WL_ROOT_LEN)
    {
      s[0] = '/';
      if (nul)
	s[1] = '\0';
      return nul ? 2 : 1;
    }
  for (long i = WL_ROOT_LEN; i < len; i++)
    s[i - WL_ROOT_LEN] = s[i];
  return len - WL_ROOT_LEN;
}

WL_INLINE long
__wl_tr_sockaddr (long addr, long *len, struct wl_sockaddr_un *sa)
{
  const struct wl_sockaddr_un *u = (const struct wl_sockaddr_un *) addr;
  if (u == 0 || *len < 3 || u->sun_family != WL_AF_UNIX || u->sun_path[0] != '/' || __wl_host_path (u->sun_path))
    return addr;
  long n = 0;
  while (n < (long) sizeof (u->sun_path) && n + 2 < *len && u->sun_path[n] != '\0')
    n++;
  if (WL_ROOT_LEN + n + 1 > sizeof (sa->sun_path))
    return addr;
  sa->sun_family = WL_AF_UNIX;
  __wl_copy (sa->sun_path, WINLINUX_ROOT, WL_ROOT_LEN);
  __wl_copy (sa->sun_path + WL_ROOT_LEN, u->sun_path, n);
  sa->sun_path[WL_ROOT_LEN + n] = '\0';
  *len = 2 + WL_ROOT_LEN + n + 1;
  return (long) sa;
}

/* Strips the root from a socket address the kernel returned; LENP points to its socklen_t.  */
WL_INLINE void
__wl_strip_sockaddr (long addr, long lenp)
{
  struct wl_sockaddr_un *u = (struct wl_sockaddr_un *) addr;
  unsigned int *len = (unsigned int *) lenp;
  if (u == 0 || len == 0 || *len <= 2 + WL_ROOT_LEN || u->sun_family != WL_AF_UNIX)
    return;
  long body = 0;
  while (body < (long) *len - 2 && body < (long) sizeof (u->sun_path) && u->sun_path[body] != '\0')
    body++;
  long n = __wl_strip (u->sun_path, body, 0);
  if (n != body)
    {
      u->sun_path[n] = '\0';
      *len -= body - n;
    }
}

/* The ucred of an SCM_CREDENTIALS message in socket control data, or 0.  */
WL_INLINE unsigned int *
__wl_cmsg_cred (long control, long len)
{
  long off = 0;
  while (control != 0 && off + 16 <= len)
    {
      long clen = *(const long *) (control + off);
      const int *type = (const int *) (control + off + 8);
      if (clen < 16 || off + clen > len)
	break;
      if (type[0] == WL_SOL_SOCKET && type[1] == WL_SCM_CREDENTIALS && clen >= 16 + 12)
	return (unsigned int *) (control + off + 16);
      off += (clen + 7) & ~7L;
    }
  return 0;
}

/* Copies a regular file for linkat, which Android apps may not use.  */
WL_NOINLINE long
__wl_copy_file (long olddir, long oldpath, long newdir, long newpath)
{
  char buf[4096];
  long in = WL_RAW (__NR_openat, olddir, oldpath, 0 /* O_RDONLY */ | 02000000 /* O_CLOEXEC */, 0, 0, 0);
  if (in < 0)
    return in;
  long st[16];
  long r = WL_RAW (__NR_fstat, in, (long) st, 0, 0, 0, 0);
  unsigned int mode = r == 0 ? ((unsigned int *) st)[4] : 0;
  if (r < 0 || (mode & 0170000) != 0100000)
    {
      WL_RAW (__NR_close, in, 0, 0, 0, 0, 0);
      return r < 0 ? r : -EPERM;
    }
  long out = WL_RAW (__NR_openat, newdir, newpath, 01 | 0100 | 0200 /* O_WRONLY|O_CREAT|O_EXCL */ | 02000000,
		     mode & 07777, 0, 0);
  if (out < 0)
    {
      WL_RAW (__NR_close, in, 0, 0, 0, 0, 0);
      return out;
    }
  unsigned int owner[2];
  if (WL_RAW (__NR_fgetxattr, in, (long) WL_OWNER_XATTR, (long) owner, sizeof (owner), 0, 0) == sizeof (owner))
    WL_RAW (__NR_fsetxattr, out, (long) WL_OWNER_XATTR, (long) owner, sizeof (owner), 0, 0);
  for (;;)
    {
      long n = WL_RAW (__NR_read, in, (long) buf, sizeof (buf), 0, 0, 0);
      if (n <= 0)
	{
	  r = n;
	  break;
	}
      for (long off = 0; off < n;)
	{
	  long w = WL_RAW (__NR_write, out, (long) (buf + off), n - off, 0, 0, 0);
	  if (w < 0)
	    {
	      n = w;
	      break;
	    }
	  off += w;
	}
      if (n < 0)
	{
	  r = n;
	  break;
	}
    }
  WL_RAW (__NR_close, in, 0, 0, 0, 0, 0);
  WL_RAW (__NR_close, out, 0, 0, 0, 0, 0);
  return r;
}

/* Virtual credentials, root at first; execve passes them on in WINLINUX_CRED, libc start-up takes them back.  */
#define WL_NGROUPS 64
struct wl_cred
{
  unsigned int uid[3];
  unsigned int gid[3];
  unsigned int ngroups;
  unsigned int groups[WL_NGROUPS];
  /* capability sets as capget returns them: effective, permitted, inheritable, low and high words */
  unsigned int cap[3][2];
};
#define WL_CRED_VAR "WINLINUX_CRED="
/* every capability up to CAP_CHECKPOINT_RESTORE (40) */
#define WL_CAP_FULL0 0xffffffffu
#define WL_CAP_FULL1 0x1ffu
#define WL_CRED_ROOT { { 0, 0, 0 }, { 0, 0, 0 }, 1, { 0 }, \
		       { { WL_CAP_FULL0, WL_CAP_FULL1 }, { WL_CAP_FULL0, WL_CAP_FULL1 }, { 0, 0 } } }
/* Credentials other processes see (SO_PEERCRED): published by pid once not root, everyone else counts as root.  */
#if IS_IN (libc)
extern struct wl_cred __wl_cred attribute_hidden;
extern void __wl_cred_init (char **envp) attribute_hidden;
extern void __wl_reg_note (void) attribute_hidden;
extern void __wl_reg_fork_child (void) attribute_hidden;
extern void __wl_reg_lookup (int pid, unsigned int *uid, unsigned int *gid) attribute_hidden;
extern int __wl_nodump attribute_hidden;
/* the program's SIGSYS action (kernel layout), run by the handler that answers the app seccomp policy's traps */
extern long __wl_sigsys_action[4] attribute_hidden;
extern int __wl_sigsys_installed attribute_hidden;
# define WL_CRED (&__wl_cred)
#else
static struct wl_cred __wl_cred_root __attribute__ ((unused)) = WL_CRED_ROOT;
# define WL_CRED (&__wl_cred_root)
# define __wl_reg_note() ((void) 0)
# define __wl_reg_lookup(pid, uid, gid) ((void) (*(uid) = *(gid) = 0))
#endif

/* The capabilities after a uid change, as the kernel adjusts them (cap_emulate_setxuid).  */
WL_INLINE void
__wl_cap_setxuid (struct wl_cred *c, const unsigned int *old)
{
  int was_root = old[0] == 0 || old[1] == 0 || old[2] == 0;
  int is_root = c->uid[0] == 0 || c->uid[1] == 0 || c->uid[2] == 0;
  if (was_root && !is_root && WL_RAW (__NR_prctl, 7 /* PR_GET_KEEPCAPS */, 0, 0, 0, 0, 0) != 1)
    c->cap[1][0] = c->cap[1][1] = 0;
  if ((was_root && !is_root) || (old[1] == 0 && c->uid[1] != 0))
    c->cap[0][0] = c->cap[0][1] = 0;
  if (old[1] != 0 && c->uid[1] == 0)
    {
      c->cap[0][0] = c->cap[1][0];
      c->cap[0][1] = c->cap[1][1];
    }
}

WL_INLINE int
__wl_cap_words (long hdr)
{
  unsigned int version = *(const unsigned int *) hdr;
  return version == 0x19980330 ? 1 : version == 0x20071026 || version == 0x20080522 ? 2 : 0;
}

WL_INLINE int
__wl_cap_self (long hdr)
{
  int pid = ((const int *) hdr)[1];
  return pid == 0 || pid == WL_RAW (__NR_getpid, 0, 0, 0, 0, 0, 0);
}

/* capget of this process, after the kernel checked the header: the virtual sets.  */
WL_INLINE void
__wl_capget (long hdr, long data)
{
  int n = __wl_cap_words (hdr);
  if (data == 0 || !__wl_cap_self (hdr))
    return;
  for (int i = 0; i < n; i++)
    for (int k = 0; k < 3; k++)
      ((unsigned int *) data)[i * 3 + k] = WL_CRED->cap[k][i];
}

/* capset of this process on the virtual sets, with the kernel's rules for what may be raised.  */
WL_NOINLINE long
__wl_capset (long hdr, long data)
{
  int n = __wl_cap_words (hdr);
  if (n == 0)
    return -EINVAL;
  if (!__wl_cap_self (hdr))
    return -EPERM;
  struct wl_cred *c = WL_CRED;
  unsigned int set[3][2] = { { 0, 0 }, { 0, 0 }, { 0, 0 } };
  for (int i = 0; i < n; i++)
    for (int k = 0; k < 3; k++)
      set[k][i] = ((const unsigned int *) data)[i * 3 + k];
  for (int i = 0; i < 2; i++)
    if ((set[1][i] & ~c->cap[1][i]) != 0 || (set[0][i] & ~set[1][i]) != 0
	|| (set[2][i] & ~(c->cap[2][i] | c->cap[1][i])) != 0)
      return -EPERM;
  for (int k = 0; k < 3; k++)
    for (int i = 0; i < 2; i++)
      c->cap[k][i] = set[k][i];
  return 0;
}

WL_INLINE int
__wl_id_in (const unsigned int *ids, unsigned int v)
{
  return v == ids[0] || v == ids[1] || v == ids[2];
}

/* The id calls on the virtual credentials, with the kernel's rules.  */
WL_INLINE long
__wl_cred_ids (long nr, long *a)
{
  struct wl_cred *c = WL_CRED;
  int uid_change = nr == __NR_setuid || nr == __NR_setreuid || nr == __NR_setresuid;
  /* the kernel asks for CAP_SETUID or CAP_SETGID in the effective set, not for euid 0 */
  int priv = (c->cap[0][0] >> (uid_change ? 7 : 6)) & 1;
  unsigned int *ids = (nr == __NR_getuid || nr == __NR_geteuid || nr == __NR_setfsuid || nr == __NR_getresuid
		       || nr == __NR_setuid || nr == __NR_setreuid || nr == __NR_setresuid) ? c->uid : c->gid;
  unsigned int v[3] = { (unsigned int) a[0], (unsigned int) a[1], (unsigned int) a[2] };
  const unsigned int none = (unsigned int) -1;
  switch (nr)
    {
    case __NR_getuid: case __NR_getgid:
      return ids[0];
    case __NR_geteuid: case __NR_getegid: case __NR_setfsuid: case __NR_setfsgid:
      return ids[1];
    case __NR_getresuid: case __NR_getresgid:
      for (int i = 0; i < 3; i++)
	if (a[i] != 0)
	  *(unsigned int *) a[i] = ids[i];
      return 0;
    case __NR_setuid: case __NR_setgid:
      if (v[0] == none)
	return -EINVAL;
      if (priv)
	ids[0] = ids[1] = ids[2] = v[0];
      else if (v[0] == ids[0] || v[0] == ids[2])
	ids[1] = v[0];
      else
	return -EPERM;
      return 0;
    case __NR_setreuid: case __NR_setregid:
      {
	unsigned int old = ids[0];
	if (!priv && ((v[0] != none && v[0] != ids[0] && v[0] != ids[1]) || (v[1] != none && !__wl_id_in (ids, v[1]))))
	  return -EPERM;
	if (v[0] != none)
	  ids[0] = v[0];
	if (v[1] != none)
	  ids[1] = v[1];
	if (v[0] != none || (v[1] != none && v[1] != old))
	  ids[2] = ids[1];
	return 0;
      }
    case __NR_setresuid: case __NR_setresgid:
      for (int i = 0; i < 3; i++)
	if (v[i] != none && !priv && !__wl_id_in (ids, v[i]))
	  return -EPERM;
      for (int i = 0; i < 3; i++)
	if (v[i] != none)
	  ids[i] = v[i];
      return 0;
    case __NR_setgroups:
      if (!priv)
	return -EPERM;
      if (a[0] < 0 || a[0] > WL_NGROUPS)
	return -EINVAL;
      for (long i = 0; i < a[0]; i++)
	c->groups[i] = ((const unsigned int *) a[1])[i];
      c->ngroups = a[0];
      return 0;
    case __NR_getgroups:
      if (a[0] < 0)
	return -EINVAL;
      if (a[0] == 0)
	return c->ngroups;
      if (a[0] < (long) c->ngroups)
	return -EINVAL;
      for (unsigned int i = 0; i < c->ngroups; i++)
	((unsigned int *) a[1])[i] = c->groups[i];
      return c->ngroups;
    }
  return -ENOSYS;
}

WL_NOINLINE long
__wl_cred_call (long nr, long *a)
{
  struct wl_cred *c = WL_CRED;
  unsigned int old[3] = { c->uid[0], c->uid[1], c->uid[2] };
  long r = __wl_cred_ids (nr, a);
  if (r == 0 && (nr == __NR_setuid || nr == __NR_setreuid || nr == __NR_setresuid))
    __wl_cap_setxuid (c, old);
  if (r == 0 && (nr == __NR_setuid || nr == __NR_setreuid || nr == __NR_setresuid || nr == __NR_setgid
		 || nr == __NR_setregid || nr == __NR_setresgid))
    __wl_reg_note ();
  return r;
}

/* Copies made for linkat count one more link each, which lock files checked by link count rely on.  */
#define WL_LINK_PAIRS 8
#if IS_IN (libc)
extern unsigned long __wl_link_pairs[WL_LINK_PAIRS][2] attribute_hidden;
# define WL_LINK_TRACK 1
# define WL_LINKS __wl_link_pairs
#else
# define WL_LINK_TRACK 0
# define WL_LINKS ((unsigned long (*)[2]) 0)
#endif

WL_INLINE long
__wl_ino_of (long dirfd, long path, long flags)
{
  long st[16];
  return WL_RAW (__NR_newfstatat, dirfd, path, (long) st, flags, 0, 0) == 0 ? st[1] : 0;
}

WL_INLINE void
__wl_link_add (unsigned long a, unsigned long b)
{
  if (!WL_LINK_TRACK || a == 0 || b == 0)
    return;
  int slot = 0;
  for (int i = 0; i < WL_LINK_PAIRS; i++)
    if (WL_LINKS[i][0] == 0)
      {
	slot = i;
	break;
      }
  WL_LINKS[slot][0] = a;
  WL_LINKS[slot][1] = b;
}

WL_INLINE unsigned int
__wl_link_extra (unsigned long ino)
{
  unsigned int n = 0;
  if (WL_LINK_TRACK)
    for (int i = 0; i < WL_LINK_PAIRS; i++)
      if (WL_LINKS[i][0] != 0 && (WL_LINKS[i][0] == ino || WL_LINKS[i][1] == ino))
	n++;
  return n;
}

/* Forgets the pairs of a file about to be unlinked.  */
WL_INLINE void
__wl_link_drop (long dirfd, long path)
{
  int any = 0;
  if (WL_LINK_TRACK)
    for (int i = 0; i < WL_LINK_PAIRS; i++)
      any |= WL_LINKS[i][0] != 0;
  if (!any)
    return;
  unsigned long ino = __wl_ino_of (dirfd, path, 0x100 /* AT_SYMLINK_NOFOLLOW */);
  for (int i = 0; ino != 0 && i < WL_LINK_PAIRS; i++)
    if (WL_LINKS[i][0] == ino || WL_LINKS[i][1] == ino)
      WL_LINKS[i][0] = WL_LINKS[i][1] = 0;
}

WL_INLINE int
__wl_streq (const char *a, const char *b)
{
  while (*a != '\0' && *a == *b)
    a++, b++;
  return *a == *b;
}

WL_INLINE char *
__wl_put_str (char *d, const char *s)
{
  while (*s != '\0')
    *d++ = *s++;
  return d;
}

WL_INLINE char *
__wl_put_num (char *d, unsigned long v)
{
  char t[24];
  int n = 0;
  do
    t[n++] = '0' + v % 10;
  while ((v /= 10) != 0);
  while (n > 0)
    *d++ = t[--n];
  return d;
}

/* Gets (OP 0), sets (1) or removes (2) the owner attribute of a file named as the *at calls do; there is no getxattrat.  */
WL_NOINLINE long
__wl_owner_xattr (int op, long dirfd, long path, long flags, unsigned int *owner)
{
  const char *p = (const char *) path;
  int nofollow = (flags & 0x100 /* AT_SYMLINK_NOFOLLOW */) != 0;
  char buf[WL_BUF + 32];
  if (p == 0 || p[0] == '\0')
    {
      long r = op == 0 ? WL_RAW (__NR_fgetxattr, dirfd, (long) WL_OWNER_XATTR, (long) owner, 8, 0, 0)
	       : op == 1 ? WL_RAW (__NR_fsetxattr, dirfd, (long) WL_OWNER_XATTR, (long) owner, 8, 0, 0)
	       : WL_RAW (__NR_fremovexattr, dirfd, (long) WL_OWNER_XATTR, 0, 0, 0, 0);
      /* an O_PATH descriptor */
      if (r != -EBADF)
	return r;
      *__wl_put_num (__wl_put_str (buf, "/proc/self/fd/"), (int) dirfd) = '\0';
      p = buf;
      nofollow = 0;
    }
  else if (p[0] != '/' && (int) dirfd != WL_AT_FDCWD)
    {
      char *d = __wl_put_num (__wl_put_str (buf, "/proc/self/fd/"), (int) dirfd);
      long n = __wl_len (p);
      if (n + (d - buf) + 2 > (long) sizeof (buf))
	return -ENAMETOOLONG;
      *d++ = '/';
      __wl_copy (d, p, n + 1);
      p = buf;
    }
  if (op == 0)
    return WL_RAW (nofollow ? __NR_lgetxattr : __NR_getxattr, (long) p, (long) WL_OWNER_XATTR, (long) owner, 8, 0, 0);
  if (op == 1)
    return WL_RAW (nofollow ? __NR_lsetxattr : __NR_setxattr, (long) p, (long) WL_OWNER_XATTR, (long) owner, 8, 0, 0);
  return WL_RAW (nofollow ? __NR_lremovexattr : __NR_removexattr, (long) p, (long) WL_OWNER_XATTR, 0, 0, 0, 0);
}

/* The owner stat reports: the virtual one for the app's own files.  */
WL_INLINE void
__wl_owner (long dirfd, long path, long flags, unsigned int *uid, unsigned int *gid)
{
  unsigned int real = WL_RAW (__NR_getuid, 0, 0, 0, 0, 0, 0);
  if (*uid != real)
    return;
  unsigned int owner[2];
  if (__wl_owner_xattr (0, dirfd, path, flags, owner) == sizeof (owner))
    {
      *uid = owner[0];
      *gid = owner[1];
      return;
    }
  *uid = 0;
  if (*gid == real)
    *gid = 0;
}

/* A file or directory made by a process that is not root gets its ids.  */
WL_INLINE void
__wl_owner_new (long dirfd, long path, long flags)
{
  struct wl_cred *c = WL_CRED;
  unsigned int owner[2] = { c->uid[1], c->gid[1] };
  if (owner[0] != 0 || owner[1] != 0)
    __wl_owner_xattr (1, dirfd, path, flags, owner);
}

/* An open that may make a file owned by a process that is not root.  */
WL_INLINE int
__wl_creates (long nr, const long *a)
{
  struct wl_cred *c = WL_CRED;
  return nr == __NR_openat && (a[2] & (0100 /* O_CREAT */ | 020000000 /* __O_TMPFILE */)) != 0
	 && (c->uid[1] != 0 || c->gid[1] != 0);
}

/* open with O_CREAT does not tell whether it made the file, so the file is made with O_EXCL.  */
WL_NOINLINE long
__wl_open_new (long *a)
{
  long flags = a[2];
  long r;
  if (flags & (0200 /* O_EXCL */ | 020000000 /* __O_TMPFILE */))
    r = WL_RAW (__NR_openat, a[0], a[1], flags, a[3], 0, 0);
  else
    {
      r = WL_RAW (__NR_openat, a[0], a[1], flags | 0200, a[3], 0, 0);
      if (r == -EEXIST)
	{
	  r = WL_RAW (__NR_openat, a[0], a[1], flags & ~0100L, a[3], 0, 0);
	  /* a dangling symbolic link, whose target O_CREAT makes */
	  if (r != -ENOENT)
	    return r;
	  r = WL_RAW (__NR_openat, a[0], a[1], flags, a[3], 0, 0);
	}
    }
  if (r >= 0)
    __wl_owner_new (r, 0, 0);
  return r;
}

/* The owner attribute is left out of attribute lists, so that tools copying attributes do not take it along.  */
WL_INLINE long
__wl_xattr_list (char *list, long r)
{
  if (list == 0 || r <= 0)
    return r;
  long out = 0;
  for (long i = 0; i < r;)
    {
      long n = __wl_len (list + i) + 1;
      if (!__wl_streq (list + i, WL_OWNER_XATTR))
	{
	  for (long k = 0; k < n; k++)
	    list[out + k] = list[i + k];
	  out += n;
	}
      i += n;
    }
  return out;
}

/* A read-only stand-in file: programs may check the access mode, and apps may not reopen memfds.  */
WL_NOINLINE long
__wl_readonly_file (const char *data, long len, long flags)
{
  static int counter;
  char path[WL_ROOT_LEN + 64];
  char *p = __wl_put_str (__wl_put_str (path, WINLINUX_ROOT), "/run/winlinux/.stand-in-");
  p = __wl_put_num (p, WL_RAW (__NR_gettid, 0, 0, 0, 0, 0, 0));
  *p++ = '-';
  *__wl_put_num (p, __atomic_fetch_add (&counter, 1, __ATOMIC_RELAXED)) = '\0';
  long w = WL_RAW (__NR_openat, WL_AT_FDCWD, (long) path, 01 | 0100 | 0200 | WL_O_CLOEXEC /* O_WRONLY|O_CREAT|O_EXCL */,
		   0400, 0, 0);
  if (w < 0)
    return w;
  long fd = WL_RAW (__NR_write, w, (long) data, len, 0, 0, 0) == len
	    ? WL_RAW (__NR_openat, WL_AT_FDCWD, (long) path, flags & WL_O_CLOEXEC, 0, 0, 0) : -EIO;
  WL_RAW (__NR_unlinkat, WL_AT_FDCWD, (long) path, 0, 0, 0, 0);
  WL_RAW (__NR_close, w, 0, 0, 0, 0, 0);
  return fd;
}

/* Apps may not list links (RTM_GETLINK, /proc/net/dev), so interfaces come from ioctls and the app's netstats.  */
#define WL_MAX_IFS 16

struct wl_if
{
  char name[16];
  int index;
  unsigned int flags;
  unsigned int mtu;
  unsigned long stats[4];	/* rx bytes, rx packets, tx bytes, tx packets */
};

/* Adds the interface named in REQ (a struct ifreq) to IFS in index order, as the kernel lists them.  */
WL_NOINLINE void
__wl_net_add (struct wl_if *ifs, int *n, long sock, char *req)
{
  for (int i = 0; i < *n; i++)
    if (__wl_streq (ifs[i].name, req))
      return;
  if (*n >= WL_MAX_IFS || WL_RAW (__NR_ioctl, sock, 0x8933 /* SIOCGIFINDEX */, (long) req, 0, 0, 0) != 0)
    return;
  struct wl_if *f = &ifs[*n];
  __wl_copy (f->name, req, 16);
  f->index = *(int *) (req + 16);
  f->flags = WL_RAW (__NR_ioctl, sock, 0x8913 /* SIOCGIFFLAGS */, (long) req, 0, 0, 0) == 0
	     ? *(unsigned short *) (req + 16) : 0;
  f->mtu = WL_RAW (__NR_ioctl, sock, 0x8921 /* SIOCGIFMTU */, (long) req, 0, 0, 0) == 0 ? *(int *) (req + 16) : 0;
  for (int i = 0; i < 4; i++)
    f->stats[i] = 0;
  for (int at = (*n)++; at > 0 && ifs[at - 1].index > ifs[at].index; at--)
    {
      struct wl_if t = ifs[at];
      ifs[at] = ifs[at - 1];
      ifs[at - 1] = t;
    }
}

WL_NOINLINE int
__wl_net_ifs (struct wl_if *ifs)
{
  long sock = WL_RAW (__NR_socket, 2 /* AF_INET */, 2 /* SOCK_DGRAM */ | WL_O_CLOEXEC, 0, 0, 0, 0);
  if (sock < 0)
    return 0;
  int n = 0;
  char buf[8192];
  struct { int len; char *buf; } ifc = { sizeof (buf), buf };
  if (WL_RAW (__NR_ioctl, sock, 0x8912 /* SIOCGIFCONF */, (long) &ifc, 0, 0, 0) == 0)
    for (int off = 0; off + 40 <= ifc.len; off += 40)
      {
	char req[40] = { 0 };
	int len = 0;
	while (len < 15 && buf[off + len] != '\0' && buf[off + len] != ':')
	  len++;
	__wl_copy (req, buf + off, len);
	__wl_net_add (ifs, &n, sock, req);
      }
  /* interfaces with IPv6 addresses only: from the address dump, which apps may still make */
  long nl = WL_RAW (__NR_socket, WL_AF_NETLINK, 3 /* SOCK_RAW */ | WL_O_CLOEXEC, 0, 0, 0, 0);
  unsigned int dump[6] = { 24, 22 /* RTM_GETADDR */ | (0x301 /* NLM_F_REQUEST | NLM_F_DUMP */ << 16), 1, 0, 0, 0 };
  unsigned int kernel[3] = { WL_AF_NETLINK, 0, 0 };
  if (nl >= 0 && WL_RAW (__NR_sendto, nl, (long) dump, 24, 0, (long) kernel, 12) == 24)
    for (int done = 0; !done; )
      {
	long r = WL_RAW (__NR_recvfrom, nl, (long) buf, sizeof (buf), 0x40 /* MSG_DONTWAIT */, 0, 0);
	if (r <= 0)
	  break;
	for (long off = 0; off + 16 <= r; )
	  {
	    unsigned int *h = (unsigned int *) (buf + off);
	    if (h[0] < 16 || off + h[0] > r || (h[1] & 0xffff) == 2 /* NLMSG_ERROR */ || (h[1] & 0xffff) == 3)
	      {
		done = 1;
		break;
	      }
	    if ((h[1] & 0xffff) == 20 /* RTM_NEWADDR */ && h[0] >= 24)
	      {
		char req[40] = { 0 };
		*(int *) (req + 16) = h[5];
		if (WL_RAW (__NR_ioctl, sock, 0x8910 /* SIOCGIFNAME */, (long) req, 0, 0, 0) == 0)
		  __wl_net_add (ifs, &n, sock, req);
	      }
	    off += (h[0] + 3) & ~3;
	  }
      }
  if (nl >= 0)
    WL_RAW (__NR_close, nl, 0, 0, 0, 0, 0);
  WL_RAW (__NR_close, sock, 0, 0, 0, 0, 0);

  char path[WL_ROOT_LEN + 32], data[2048];
  *__wl_put_str (__wl_put_str (path, WINLINUX_ROOT), "/run/winlinux/netstats") = '\0';
  long fd = WL_RAW (__NR_openat, WL_AT_FDCWD, (long) path, WL_O_CLOEXEC, 0, 0, 0);
  long len = fd >= 0 ? WL_RAW (__NR_read, fd, (long) data, sizeof (data) - 1, 0, 0, 0) : 0;
  if (fd >= 0)
    WL_RAW (__NR_close, fd, 0, 0, 0, 0, 0);
  /* lines of: name rx_bytes rx_packets tx_bytes tx_packets */
  for (long i = 0; i < len; )
    {
      long s = i;
      while (i < len && data[i] != ' ' && data[i] != '\n')
	i++;
      struct wl_if *f = 0;
      for (int k = 0; k < n && i - s < 16; k++)
	{
	  long m = 0;
	  while (m < i - s && ifs[k].name[m] == data[s + m])
	    m++;
	  if (m == i - s && ifs[k].name[m] == '\0')
	    f = &ifs[k];
	}
      for (int k = 0; k < 4 && i < len && data[i] == ' '; k++)
	{
	  unsigned long v = 0;
	  for (i++; i < len && data[i] >= '0' && data[i] <= '9'; i++)
	    v = v * 10 + (data[i] - '0');
	  if (f != 0)
	    f->stats[k] = v;
	}
      while (i < len && data[i++] != '\n')
	;
    }
  return n;
}

WL_INLINE long
__wl_read_num (const char *path)
{
  char num[32];
  long fd = WL_RAW (__NR_openat, WL_AT_FDCWD, (long) path, WL_O_CLOEXEC, 0, 0, 0);
  if (fd < 0)
    return -1;
  long n = WL_RAW (__NR_read, fd, (long) num, sizeof (num), 0, 0, 0);
  WL_RAW (__NR_close, fd, 0, 0, 0, 0, 0);
  long v = 0;
  for (long i = 0; i < n && num[i] >= '0' && num[i] <= '9'; i++)
    v = v * 10 + (num[i] - '0');
  return v;
}

/* Microseconds CPU N has been idle and its idle period count (ENTRIES) from cpuidle, or -1.  */
WL_NOINLINE long
__wl_cpu_idle_us (long cpu, unsigned long *entries)
{
  char path[96];
  long total = -1;
  *entries = 0;
  for (long s = 0; s < 16; s++)
    {
      char *p = __wl_put_num (__wl_put_str (path, "/sys/devices/system/cpu/cpu"), cpu);
      p = __wl_put_num (__wl_put_str (p, "/cpuidle/state"), s);
      *__wl_put_str (p, "/time") = '\0';
      long v = __wl_read_num (path);
      if (v < 0)
	break;
      total = (total < 0 ? 0 : total) + v;
      *__wl_put_str (p, "/usage") = '\0';
      v = __wl_read_num (path);
      *entries += v > 0 ? v : 0;
    }
  return total;
}

/* cpuidle credits idle time only when a period ends: times grow by a share that follows ended periods, or busy ones */
#define WL_MAX_CPUS 64
struct wl_cpu_time
{
  unsigned long at;		/* the last reading */
  unsigned long ended_at, ended_idle_us, entries;	/* the last reading with more idle periods */
  unsigned long busy, idle;	/* given out, in microseconds */
  long share;			/* idle share, 1 << 16 for all idle */
};
#if IS_IN (libc)
extern struct wl_cpu_time __wl_cpu_times[WL_MAX_CPUS] attribute_hidden;
extern int __wl_cpu_times_lock attribute_hidden;
#endif

/* Busy and idle microseconds of CPU N since boot, suspend excluded; 0 when unknown.  */
WL_NOINLINE void
__wl_cpu_time (long cpu, unsigned long now, unsigned long *busy, unsigned long *idle)
{
  unsigned long entries;
  long idle_us = __wl_cpu_idle_us (cpu, &entries);
  *busy = *idle = 0;
  if (idle_us < 0)
    return;
  *idle = idle_us < (long) now ? idle_us : now;
  *busy = now - *idle;
#if IS_IN (libc)
  if (cpu >= WL_MAX_CPUS)
    return;
  while (__atomic_exchange_n (&__wl_cpu_times_lock, 1, __ATOMIC_ACQUIRE))
    ;
  struct wl_cpu_time *t = &__wl_cpu_times[cpu];
  if (t->at == 0)
    {
      t->busy = *busy;
      t->idle = *idle;
      t->share = now > 0 ? (long) ((*idle << 16) / now) : 0;
      t->ended_at = now;
      t->ended_idle_us = idle_us;
      t->entries = entries;
    }
  else if (now > t->at)
    {
      long dt = now - t->at, span = now - t->ended_at;
      if (entries != t->entries)
	{
	  long instant = ((idle_us - (long) t->ended_idle_us) << 16) / span;
	  t->share += (instant - t->share) * span / (span + 4000000);
	  t->ended_at = now;
	  t->ended_idle_us = idle_us;
	  t->entries = entries;
	}
      else if (span > 3000000)
	t->share -= t->share * dt / (dt + 4000000);
      long share = t->share < 0 ? 0 : t->share > 65536 ? 65536 : t->share;
      unsigned long idle_part = ((unsigned long) dt * share) >> 16;
      t->idle += idle_part;
      t->busy += dt - idle_part;
    }
  t->at = now;
  *busy = t->busy;
  *idle = t->idle;
  __atomic_store_n (&__wl_cpu_times_lock, 0, __ATOMIC_RELEASE);
#endif
}

/* Stand-ins for the /proc files Android hides from apps, from what an app can still find out.  */
WL_NOINLINE long
__wl_proc_standin (int which, long flags)
{
  char buf[4096];
  char *d = buf;
  long boot[2], now[2];
  WL_RAW (__NR_clock_gettime, 7 /* CLOCK_BOOTTIME */, (long) boot, 0, 0, 0, 0);
  if (which == 1)
    {
      unsigned long cs = boot[1] / 10000000;
      d = __wl_put_num (d, boot[0]);
      *d++ = '.';
      *d++ = '0' + cs / 10;
      *d++ = '0' + cs % 10;
      d = __wl_put_str (d, " 0.00\n");
    }
  else if (which == 2)
    d = __wl_put_str (d, "0.00 0.00 0.00 1/1 1\n");
  else if (which == 4)
    d = __wl_put_str (d, "Filename\t\t\t\tType\t\tSize\t\tUsed\t\tPriority\n");
  /* the kernel's default overflow ids, which bubblewrap reads before it tries namespaces */
  else if (which == 6)
    d = __wl_put_str (d, "65534\n");
  else if (which == 5)
    {
      struct wl_if ifs[WL_MAX_IFS];
      int n = __wl_net_ifs (ifs);
      d = __wl_put_str (d, "Inter-|   Receive                                                |  Transmit\n"
			   " face |bytes    packets errs drop fifo frame compressed multicast"
			   "|bytes    packets errs drop fifo colls carrier compressed\n");
      for (int i = 0; i < n; i++)
	{
	  d = __wl_put_str (__wl_put_str (d, " "), ifs[i].name);
	  d = __wl_put_num (__wl_put_str (d, ": "), ifs[i].stats[0]);
	  d = __wl_put_num (__wl_put_str (d, " "), ifs[i].stats[1]);
	  d = __wl_put_num (__wl_put_str (d, " 0 0 0 0 0 0 "), ifs[i].stats[2]);
	  d = __wl_put_num (__wl_put_str (d, " "), ifs[i].stats[3]);
	  d = __wl_put_str (d, " 0 0 0 0 0 0\n");
	}
    }
  else
    {
      /* a CPU runs since boot without suspend, as cpuidle counts it */
      unsigned long mask[4] = { 0 };
      long n = WL_RAW (__NR_sched_getaffinity, 0, sizeof (mask), (long) mask, 0, 0, 0);
      long running[2];
      WL_RAW (__NR_clock_gettime, 1 /* CLOCK_MONOTONIC */, (long) running, 0, 0, 0, 0);
      WL_RAW (__NR_clock_gettime, 0 /* CLOCK_REALTIME */, (long) now, 0, 0, 0, 0);
      unsigned long us = running[0] * 1000000 + running[1] / 1000, all_busy = 0, all_idle = 0;
      char lines[3072];
      char *l = lines;
      for (long i = 0; i < n * 8 && i < WL_MAX_CPUS; i++)
	if ((mask[i / 64] >> (i % 64)) & 1)
	  {
	    unsigned long busy, idle;
	    __wl_cpu_time (i, us, &busy, &idle);
	    busy /= 10000;
	    idle /= 10000;
	    all_busy += busy;
	    all_idle += idle;
	    l = __wl_put_num (__wl_put_str (l, "cpu"), i);
	    l = __wl_put_num (__wl_put_str (l, " "), busy);
	    l = __wl_put_num (__wl_put_str (l, " 0 0 "), idle);
	    l = __wl_put_str (l, " 0 0 0 0 0 0\n");
	  }
      d = __wl_put_num (__wl_put_str (d, "cpu  "), all_busy);
      d = __wl_put_num (__wl_put_str (d, " 0 0 "), all_idle);
      d = __wl_put_str (d, " 0 0 0 0 0 0\n");
      __wl_copy (d, lines, l - lines);
      d += l - lines;
      d = __wl_put_str (d, "intr 0\nctxt 0\nbtime ");
      d = __wl_put_num (d, now[0] - boot[0]);
      d = __wl_put_str (d, "\nprocesses 0\nprocs_running 1\nprocs_blocked 0\nsoftirq 0\n");
    }
  return __wl_readonly_file (buf, d - buf, flags);
}

/* Stand-ins open: programs such as top keep /proc/stat open and read it again from the start.  */
#define WL_STANDINS 16
struct wl_standin
{
  int fd;			/* plus one, 0 when the slot is free */
  int which;
  unsigned long ino;
};
#if IS_IN (libc)
extern struct wl_standin __wl_standins[WL_STANDINS] attribute_hidden;
#endif

WL_INLINE unsigned long
__wl_fd_ino (long fd)
{
  long st[16];
  return WL_RAW (__NR_fstat, fd, (long) st, 0, 0, 0, 0) == 0 ? st[1] : 0;
}

WL_NOINLINE long
__wl_proc_fake (const char *p, long flags, long r, int track)
{
  int which = __wl_streq (p, "/proc/uptime") ? 1 : __wl_streq (p, "/proc/loadavg") ? 2
	      : __wl_streq (p, "/proc/stat") ? 3 : __wl_streq (p, "/proc/swaps") ? 4
	      : __wl_streq (p, "/proc/net/dev") || __wl_streq (p, "/proc/self/net/dev") ? 5
	      : __wl_streq (p, "/proc/sys/kernel/overflowuid") || __wl_streq (p, "/proc/sys/kernel/overflowgid") ? 6 : 0;
  if (which == 0)
    {
      /* audit files of a process, as on a kernel without audit */
      long n = __wl_len (p);
      if (__wl_prefix (p, "/proc", 5)
	  && ((n > 9 && __wl_streq (p + n - 9, "/loginuid")) || (n > 10 && __wl_streq (p + n - 10, "/sessionid"))))
	return -ENOENT;
      return r;
    }
  long fd = __wl_proc_standin (which, flags);
  if (fd < 0)
    return r;
#if IS_IN (libc)
  for (int i = 0; track && i < WL_STANDINS; i++)
    {
      int empty = 0;
      if (__atomic_compare_exchange_n (&__wl_standins[i].fd, &empty, -1, 0, __ATOMIC_ACQ_REL, __ATOMIC_RELAXED))
	{
	  __wl_standins[i].which = which;
	  __wl_standins[i].ino = __wl_fd_ino (fd);
	  __atomic_store_n (&__wl_standins[i].fd, fd + 1, __ATOMIC_RELEASE);
	  break;
	}
    }
#endif
  return fd;
}

/* A stand-in read again from the start gets the current content, on the same descriptor.  */
WL_NOINLINE void
__wl_standin_rewind (long fd)
{
#if IS_IN (libc)
  for (int i = 0; i < WL_STANDINS; i++)
    if (__atomic_load_n (&__wl_standins[i].fd, __ATOMIC_ACQUIRE) == fd + 1)
      {
	if (__wl_fd_ino (fd) != __wl_standins[i].ino)
	  {
	    __atomic_store_n (&__wl_standins[i].fd, 0, __ATOMIC_RELEASE);
	    return;
	  }
	long cloexec = WL_RAW (__NR_fcntl, fd, 1 /* F_GETFD */, 0, 0, 0, 0) == 1 ? WL_O_CLOEXEC : 0;
	long fresh = __wl_proc_standin (__wl_standins[i].which, WL_O_CLOEXEC);
	if (fresh >= 0)
	  {
	    if (WL_RAW (__NR_dup3, fresh, fd, cloexec, 0, 0, 0) >= 0)
	      __wl_standins[i].ino = __wl_fd_ino (fd);
	    WL_RAW (__NR_close, fresh, 0, 0, 0, 0, 0);
	  }
	return;
      }
#endif
}

WL_INLINE void
__wl_standin_close (long fd)
{
#if IS_IN (libc)
  for (int i = 0; i < WL_STANDINS; i++)
    if (__atomic_load_n (&__wl_standins[i].fd, __ATOMIC_ACQUIRE) == fd + 1)
      __atomic_store_n (&__wl_standins[i].fd, 0, __ATOMIC_RELEASE);
#endif
}

/* Route netlink proxy: link requests are answered here, others go through a real netlink socket.  */
#define WL_NL_MAX 16
struct wl_nl
{
  int fd, peer, real;		/* each plus one, 0 when the slot is free */
};
#if IS_IN (libc)
extern struct wl_nl __wl_nl[WL_NL_MAX] attribute_hidden;
#endif

WL_INLINE struct wl_nl *
__wl_nl_find (long fd)
{
#if IS_IN (libc)
  if (fd >= 0)
    for (int i = 0; i < WL_NL_MAX; i++)
      if (__atomic_load_n (&__wl_nl[i].fd, __ATOMIC_ACQUIRE) == fd + 1 && __wl_nl[i].real != 0)
	return &__wl_nl[i];
#endif
  return 0;
}

WL_NOINLINE long
__wl_nl_socket (long type)
{
#if IS_IN (libc)
  long real = WL_RAW (__NR_socket, WL_AF_NETLINK, 3 /* SOCK_RAW */ | WL_O_CLOEXEC, 0, 0, 0, 0);
  if (real < 0)
    return real;
  /* bound now (apps may not bind), so that every reply carries the port the program learns */
  unsigned int noop[4] = { 16, 1 /* NLMSG_NOOP */ | (1 /* NLM_F_REQUEST */ << 16), 0, 0 };
  unsigned int kernel[3] = { WL_AF_NETLINK, 0, 0 };
  WL_RAW (__NR_sendto, real, (long) noop, 16, 0, (long) kernel, 12);
  int sv[2];
  long r = WL_RAW (__NR_socketpair, WL_AF_UNIX, 2 /* SOCK_DGRAM */ | WL_O_CLOEXEC | (type & 04000 /* SOCK_NONBLOCK */),
		   0, (long) sv, 0, 0);
  if (r < 0)
    {
      WL_RAW (__NR_close, real, 0, 0, 0, 0, 0);
      return r;
    }
  if (!(type & WL_O_CLOEXEC))
    WL_RAW (__NR_fcntl, sv[0], 2 /* F_SETFD */, 0, 0, 0, 0);
  WL_RAW (__NR_fcntl, sv[1], 4 /* F_SETFL */, 04000 /* O_NONBLOCK */, 0, 0, 0);
  for (int i = 0; i < WL_NL_MAX; i++)
    {
      int empty = 0;
      if (__atomic_compare_exchange_n (&__wl_nl[i].fd, &empty, sv[0] + 1, 0, __ATOMIC_ACQ_REL, __ATOMIC_RELAXED))
	{
	  __wl_nl[i].peer = sv[1] + 1;
	  __atomic_store_n (&__wl_nl[i].real, real + 1, __ATOMIC_RELEASE);
	  return sv[0];
	}
    }
  WL_RAW (__NR_close, sv[0], 0, 0, 0, 0, 0);
  WL_RAW (__NR_close, sv[1], 0, 0, 0, 0, 0);
  return real;
#else
  return -EAFNOSUPPORT;
#endif
}

WL_NOINLINE void
__wl_nl_close (struct wl_nl *s)
{
  WL_RAW (__NR_close, s->peer - 1, 0, 0, 0, 0, 0);
  WL_RAW (__NR_close, s->real - 1, 0, 0, 0, 0, 0);
  s->real = 0;
  s->peer = 0;
  __atomic_store_n (&s->fd, 0, __ATOMIC_RELEASE);
}

WL_INLINE unsigned int
__wl_nl_port (struct wl_nl *s)
{
  unsigned int addr[3] = { 0, 0, 0 };
  unsigned int len = sizeof (addr);
  WL_RAW (__NR_getsockname, s->real - 1, (long) addr, (long) &len, 0, 0, 0);
  return addr[1];
}

/* The address of the kernel, or of the socket itself (PORT), into a struct sockaddr_nl.  */
WL_INLINE void
__wl_nl_addr (long addr, long len, unsigned int port)
{
  if (addr == 0 || len == 0)
    return;
  unsigned int a[3] = { WL_AF_NETLINK, port, 0 };
  unsigned int n = *(unsigned int *) len < 12 ? *(unsigned int *) len : 12;
  __wl_copy ((char *) addr, (const char *) a, n);
  *(unsigned int *) len = 12;
}

WL_INLINE char *
__wl_nla (char *d, int type, const void *data, int len)
{
  unsigned short *h = (unsigned short *) d;
  h[0] = 4 + len;
  h[1] = type;
  __wl_copy (d + 4, (const char *) data, len);
  for (int i = 4 + len; i & 3; i++)
    d[i] = 0;
  return d + ((4 + len + 3) & ~3);
}

WL_INLINE char *
__wl_nl_head (char *d, unsigned int len, int type, int flags, unsigned int seq, unsigned int port)
{
  unsigned int *h = (unsigned int *) d;
  h[0] = len;
  h[1] = type | (flags << 16);
  h[2] = seq;
  h[3] = port;
  return d + 16;
}

WL_NOINLINE void
__wl_nl_error (struct wl_nl *s, const char *req, int error, unsigned int port)
{
  char msg[36];
  int *e = (int *) __wl_nl_head (msg, sizeof (msg), 2 /* NLMSG_ERROR */, 0, ((const unsigned int *) req)[2], port);
  e[0] = error;
  __wl_copy ((char *) (e + 1), req, 16);
  WL_RAW (__NR_sendto, s->peer - 1, (long) msg, sizeof (msg), 0, 0, 0);
}

/* RTM_NEWLINK for an interface; DUMP marks it as part of a dump.  */
WL_NOINLINE char *
__wl_nl_link (char *d, const struct wl_if *f, unsigned int seq, unsigned int port, int dump)
{
  char *start = d;
  d += 16;
  unsigned short type = (f->flags & 0x8) ? 772 /* ARPHRD_LOOPBACK */ : (f->flags & 0x2) ? 1 /* ARPHRD_ETHER */
			: 519 /* ARPHRD_RAWIP, as Android's cellular data */;
  unsigned int info[4] = { (unsigned int) type << 16, f->index, f->flags | ((f->flags & 0x40) ? 0x10000 : 0), 0 };
  __wl_copy (d, (const char *) info, 16);
  d += 16;
  d = __wl_nla (d, 3 /* IFLA_IFNAME */, f->name, __wl_len (f->name) + 1);
  d = __wl_nla (d, 4 /* IFLA_MTU */, &f->mtu, 4);
  unsigned int txqlen = 1000;
  d = __wl_nla (d, 13 /* IFLA_TXQLEN */, &txqlen, 4);
  unsigned char operstate = (f->flags & 0x8) ? 0 /* IF_OPER_UNKNOWN */ : (f->flags & 0x40) ? 6 /* UP */ : 2 /* DOWN */;
  d = __wl_nla (d, 16 /* IFLA_OPERSTATE */, &operstate, 1);
  unsigned long stats64[24] = { f->stats[1], f->stats[3], f->stats[0], f->stats[2] };
  d = __wl_nla (d, 23 /* IFLA_STATS64 */, stats64, sizeof (stats64));
  unsigned int stats[24] = { f->stats[1], f->stats[3], f->stats[0], f->stats[2] };
  d = __wl_nla (d, 7 /* IFLA_STATS */, stats, sizeof (stats));
  __wl_nl_head (start, d - start, 16 /* RTM_NEWLINK */, dump ? 2 /* NLM_F_MULTI */ : 0, seq, port);
  return d;
}

WL_NOINLINE void
__wl_nl_getlink (struct wl_nl *s, const char *req, unsigned int len, unsigned int port)
{
  const unsigned int *h = (const unsigned int *) req;
  unsigned int flags = h[1] >> 16, seq = h[2];
  int dump = (flags & 0x300) != 0, index = len >= 24 ? *(const int *) (req + 20) : 0;
  const char *name = 0;
  for (unsigned int off = 32; off + 4 <= len; )
    {
      const unsigned short *a = (const unsigned short *) (req + off);
      if (a[0] < 4 || off + a[0] > len)
	break;
      if (a[1] == 3 /* IFLA_IFNAME */)
	name = req + off + 4;
      off += (a[0] + 3) & ~3;
    }
  struct wl_if ifs[WL_MAX_IFS];
  int n = __wl_net_ifs (ifs), found = 0;
  char out[WL_MAX_IFS * 400 + 32];
  char *d = out;
  for (int i = 0; i < n; i++)
    if (dump || (index > 0 ? ifs[i].index == index : name != 0 && __wl_streq (ifs[i].name, name)))
      {
	d = __wl_nl_link (d, &ifs[i], seq, port, dump);
	found = 1;
      }
  if (d > out)
    WL_RAW (__NR_sendto, s->peer - 1, (long) out, d - out, 0, 0, 0);
  if (dump)
    {
      char done[20];
      *(int *) __wl_nl_head (done, sizeof (done), 3 /* NLMSG_DONE */, 2 /* NLM_F_MULTI */, seq, port) = 0;
      WL_RAW (__NR_sendto, s->peer - 1, (long) done, sizeof (done), 0, 0, 0);
    }
  else if (!found)
    __wl_nl_error (s, req, -ENODEV, port);
  else if (flags & 4 /* NLM_F_ACK */)
    __wl_nl_error (s, req, 0, port);
}

WL_NOINLINE long __wl_nl_send (struct wl_nl *s, const char *buf, long len);

WL_NOINLINE long
__wl_nl_sendmsg (struct wl_nl *s, const long *m)
{
  char buf[4096];
  long len = 0;
  const long *iov = (const long *) m[2];
  for (long i = 0; i < m[3]; i++)
    {
      if (len + iov[i * 2 + 1] > (long) sizeof (buf))
	return -EMSGSIZE;
      __wl_copy (buf + len, (const char *) iov[i * 2], iov[i * 2 + 1]);
      len += iov[i * 2 + 1];
    }
  return __wl_nl_send (s, buf, len);
}

/* Handles the messages a program sends on an emulated socket; returns what send returns.  */
WL_NOINLINE long
__wl_nl_send (struct wl_nl *s, const char *buf, long len)
{
  unsigned int port = __wl_nl_port (s);
  unsigned int kernel[3] = { WL_AF_NETLINK, 0, 0 };
  for (long off = 0; off + 16 <= len; )
    {
      unsigned int mlen = ((const unsigned int *) (buf + off))[0];
      if (mlen < 16 || off + mlen > len)
	break;
      if ((((const unsigned int *) (buf + off))[1] & 0xffff) == 18 /* RTM_GETLINK */)
	__wl_nl_getlink (s, buf + off, mlen, port);
      else
	{
	  long r = WL_RAW (__NR_sendto, s->real - 1, (long) (buf + off), mlen, 0, (long) kernel, 12);
	  if (r < 0)
	    __wl_nl_error (s, buf + off, r, port);
	  /* the kernel queues each reply (each part of a dump) while it is sent or the previous part read */
	  char reply[16384];
	  long n;
	  while ((n = WL_RAW (__NR_recvfrom, s->real - 1, (long) reply, sizeof (reply), 0x40 /* MSG_DONTWAIT */, 0, 0)) > 0)
	    WL_RAW (__NR_sendto, s->peer - 1, (long) reply, n, 0, 0, 0);
	}
      off += (mlen + 3) & ~3;
    }
  return len;
}

WL_INLINE char *
__wl_put_hex16 (char *d, unsigned long v)
{
  for (int i = 15; i >= 0; i--)
    *d++ = "0123456789abcdef"[(v >> (i * 4)) & 15];
  return d;
}

/* The pid a /proc/.../<NAME> path is about, 0 for the caller, -1 for other paths.  */
WL_INLINE long
__wl_proc_pid_file (const char *p, const char *name)
{
  if (!__wl_prefix (p, "/proc", 5))
    return -1;
  p += 6;
  long pid = 0;
  if (p[0] == 's' && p[1] == 'e' && p[2] == 'l' && p[3] == 'f' && p[4] == '/')
    p += 5;
  else if (__wl_prefix (p, "thread-self", 11))
    p += 12;
  else
    {
      if (*p < '0' || *p > '9')
	return -1;
      while (*p >= '0' && *p <= '9')
	pid = pid * 10 + (*p++ - '0');
      if (*p++ != '/')
	return -1;
    }
  if (__wl_prefix (p, "task", 4))
    {
      p += 5;
      while (*p >= '0' && *p <= '9')
	p++;
      if (*p++ != '/')
	return -1;
    }
  return __wl_streq (p, name) ? pid : -1;
}

#define __wl_status_pid(p) __wl_proc_pid_file (p, "status")

/* /proc/<pid>/cgroup as under logind, for libsystemd to find the session of a process.  */
WL_NOINLINE long
__wl_proc_cgroup (long pid, long flags, long r)
{
  unsigned int uid = 0, gid;
  if (pid == 1)
    ;
  else if (r < 0)
    return r;
  else if (pid == 0 || pid == WL_RAW (__NR_getpid, 0, 0, 0, 0, 0, 0))
    uid = WL_CRED->uid[0];
  else
    {
      char dir[32];
      long st[16];
      *__wl_put_num (__wl_put_str (dir, "/proc/"), pid) = '\0';
      /* a process of another app keeps its real cgroups */
      if (WL_RAW (__NR_newfstatat, WL_AT_FDCWD, (long) dir, (long) st, 0, 0, 0) != 0
	  || ((unsigned int *) st)[6] != (unsigned int) WL_RAW (__NR_getuid, 0, 0, 0, 0, 0, 0))
	return r;
      __wl_reg_lookup (pid, &uid, &gid);
    }
  char buf[128];
  char *d = __wl_put_str (buf, "0::");
  if (pid == 1)
    d = __wl_put_str (d, "/init.scope");
  else if (uid >= 1000 && uid != 65534)
    {
      d = __wl_put_num (__wl_put_str (d, "/user.slice/user-"), uid);
      d = __wl_put_num (__wl_put_str (d, ".slice/session-"), uid);
      d = __wl_put_str (d, ".scope");
    }
  else
    d = __wl_put_str (d, "/system.slice");
  *d++ = '\n';
  long fd = __wl_readonly_file (buf, d - buf, flags);
  if (fd < 0 || r < 0)
    return fd >= 0 ? fd : r;
  /* keep the descriptor number the kernel handed out */
  WL_RAW (__NR_dup3, fd, r, (flags & WL_O_CLOEXEC) ? WL_O_CLOEXEC : 0, 0, 0, 0);
  WL_RAW (__NR_close, fd, 0, 0, 0, 0, 0);
  return r;
}

/* /proc/<pid>/status with the virtual ids and capabilities, which ps and libcap-ng read there.  */
WL_NOINLINE long
__wl_proc_status (long pid, long flags, long fd)
{
  char in[4096], out[4608];
  long n = 0, r;
  while (n < (long) sizeof (in) - 1
	 && (r = WL_RAW (__NR_read, fd, (long) (in + n), sizeof (in) - 1 - n, 0, 0, 0)) > 0)
    n += r;
  in[n] = '\0';
  struct wl_cred *c = WL_CRED;
  unsigned int self = WL_RAW (__NR_getpid, 0, 0, 0, 0, 0, 0);
  unsigned int real = WL_RAW (__NR_getuid, 0, 0, 0, 0, 0, 0);
  unsigned int uid[4], gid[4], ngroups, groups[WL_NGROUPS];
  unsigned long cap[5];
  int other = pid != 0 && pid != self;
  if (other)
    {
      /* a process of another app keeps its real ids */
      const char *u = in;
      while (*u != '\0' && !(u[0] == 'U' && u[1] == 'i' && u[2] == 'd' && u[3] == ':'))
	u++;
      unsigned int first = 0;
      for (u += 4; *u == '\t' || *u == ' '; u++)
	;
      while (*u >= '0' && *u <= '9')
	first = first * 10 + (*u++ - '0');
      if (first != real)
	{
	  WL_RAW (__NR_lseek, fd, 0, 0, 0, 0, 0);
	  return fd;
	}
      unsigned int u0, g0;
      __wl_reg_lookup (pid, &u0, &g0);
      for (int i = 0; i < 4; i++)
	uid[i] = u0, gid[i] = g0;
      ngroups = 1;
      groups[0] = g0;
      unsigned long full = u0 == 0 ? ((unsigned long) WL_CAP_FULL1 << 32 | WL_CAP_FULL0) : 0;
      cap[0] = 0, cap[1] = cap[2] = full;
    }
  else
    {
      for (int i = 0; i < 3; i++)
	uid[i] = c->uid[i], gid[i] = c->gid[i];
      uid[3] = c->uid[1], gid[3] = c->gid[1];
      ngroups = c->ngroups;
      for (unsigned int i = 0; i < ngroups; i++)
	groups[i] = c->groups[i];
      for (int k = 0; k < 3; k++)
	cap[2 - k] = (unsigned long) c->cap[k][1] << 32 | c->cap[k][0];	/* CapInh, CapPrm, CapEff */
    }
  cap[3] = (unsigned long) WL_CAP_FULL1 << 32 | WL_CAP_FULL0;	/* CapBnd */
  cap[4] = 0;							/* CapAmb */
  static const char *const caps[5] = { "CapInh:", "CapPrm:", "CapEff:", "CapBnd:", "CapAmb:" };
  char *d = out;
  for (const char *l = in; *l != '\0';)
    {
      const char *e = l;
      while (*e != '\0' && *e != '\n')
	e++;
      int done = 0;
      if (l[0] == 'U' && l[1] == 'i' && l[2] == 'd' && l[3] == ':')
	{
	  d = __wl_put_str (d, "Uid:");
	  for (int i = 0; i < 4; i++)
	    *d++ = '\t', d = __wl_put_num (d, uid[i]);
	  done = 1;
	}
      else if (l[0] == 'G' && l[1] == 'i' && l[2] == 'd' && l[3] == ':')
	{
	  d = __wl_put_str (d, "Gid:");
	  for (int i = 0; i < 4; i++)
	    *d++ = '\t', d = __wl_put_num (d, gid[i]);
	  done = 1;
	}
      else if (l[0] == 'G' && l[1] == 'r' && l[2] == 'o' && l[3] == 'u' && l[4] == 'p' && l[5] == 's' && l[6] == ':')
	{
	  d = __wl_put_str (d, "Groups:\t");
	  for (unsigned int i = 0; i < ngroups; i++)
	    d = __wl_put_num (d, groups[i]), *d++ = ' ';
	  done = 1;
	}
      else
	for (int k = 0; k < 5; k++)
	  {
	    const char *s = caps[k];
	    int i = 0;
	    while (s[i] != '\0' && l[i] == s[i])
	      i++;
	    if (s[i] == '\0')
	      {
		d = __wl_put_hex16 (__wl_put_str (__wl_put_str (d, s), "\t"), cap[k]);
		done = 1;
		break;
	      }
	  }
      if (!done)
	for (const char *s = l; s < e; s++)
	  *d++ = *s;
      if (*e == '\n')
	*d++ = '\n', e++;
      l = e;
      if (d > out + sizeof (out) - 256)
	break;
    }
  long m = __wl_readonly_file (out, d - out, flags);
  if (m < 0)
    {
      WL_RAW (__NR_lseek, fd, 0, 0, 0, 0, 0);
      return fd;
    }
  if (m != fd)
    {
      /* keep the descriptor number the kernel handed out */
      WL_RAW (__NR_dup3, m, fd, (flags & WL_O_CLOEXEC) ? WL_O_CLOEXEC : 0, 0, 0, 0);
      WL_RAW (__NR_close, m, 0, 0, 0, 0, 0);
    }
  return fd;
}

/* stat of a stand-in /proc file (stat is refused too): the memfd's attributes, read-only like the real file.  */
WL_NOINLINE long
__wl_proc_fake_stat (const char *p, long nr, long buf, long r)
{
  long fd = __wl_proc_fake (p, WL_O_CLOEXEC, -1, 0);
  if (fd < 0)
    return r;
  long s;
  if (nr == __NR_statx)
    {
      s = WL_RAW (__NR_statx, fd, (long) "", 0x1000 /* AT_EMPTY_PATH */, 0x7ff /* STATX_BASIC_STATS */, buf, 0);
      if (s == 0)
	*(unsigned short *) (buf + 28) = 0100444;
    }
  else
    {
      s = WL_RAW (__NR_fstat, fd, buf, 0, 0, 0, 0);
      if (s == 0)
	*(unsigned int *) (buf + 16) = 0100444;
    }
  WL_RAW (__NR_close, fd, 0, 0, 0, 0, 0);
  return s == 0 ? 0 : r;
}

/* Root ignores permission bits that stop the app, the real owner: the owner's bits are added and the call retried.  */
WL_INLINE int
__wl_dac_bits (long dirfd, long path, unsigned int want)
{
  long st[16];
  if (WL_RAW (__NR_newfstatat, dirfd, path, (long) st, 0, 0, 0) != 0)
    return 0;
  unsigned int mode = ((unsigned int *) st)[4], uid = ((unsigned int *) st)[6];
  if (uid != (unsigned int) WL_RAW (__NR_getuid, 0, 0, 0, 0, 0, 0))
    return 0;
  if ((mode & 0170000) == 0040000)
    want = 0700;
  if ((mode & want) == want)
    return 0;
  return WL_RAW (__NR_fchmodat, dirfd, path, (mode | want) & 07777, 0, 0, 0) == 0;
}

WL_NOINLINE int
__wl_dac_fix (long dirfd, long path)
{
  const char *p = (const char *) path;
  if (p == 0)
    return 0;
  char parent[WL_BUF];
  long n = __wl_len (p), cut = -1;
  for (long i = 0; i < n && i < WL_BUF - 1; i++)
    if (p[i] == '/')
      cut = i;
  if (cut < 0)
    parent[0] = '.', parent[1] = '\0';
  else if (cut == 0)
    parent[0] = '/', parent[1] = '\0';
  else
    {
      __wl_copy (parent, p, cut);
      parent[cut] = '\0';
    }
  int fixed = __wl_dac_bits (dirfd, (long) parent, 0700);
  return __wl_dac_bits (dirfd, path, 0600) | fixed;
}

WL_NOINLINE long
__wl_dac_retry (long nr, long *a, long r)
{
  if (!((WL_CRED->cap[0][0] >> 1) & 1) /* CAP_DAC_OVERRIDE */)
    return r;
  int fixed;
  switch (nr)
    {
#ifdef __NR_renameat
    case __NR_renameat:
#endif
    case __NR_renameat2: case __NR_linkat:
      fixed = __wl_dac_fix (a[0], a[1]) | __wl_dac_fix (a[2], a[3]);
      break;
    case __NR_symlinkat:
      fixed = __wl_dac_fix (a[1], a[2]);
      break;
    default:
      fixed = __wl_dac_fix (a[0], a[1]);
      break;
    }
  return fixed ? WL_RAW (nr, a[0], a[1], a[2], a[3], a[4], a[5]) : r;
}

/* Apps may not chroot: into an empty directory (privilege separation) it may as well do nothing.  */
WL_NOINLINE long
__wl_chroot (long path)
{
  char tbuf[WL_BUF];
  char ents[1024];
  const char *p = (const char *) path;
  if (p != 0 && p[0] == '/' && p[1] == '\0')
    return 0;
  long fd = WL_RAW (__NR_openat, WL_AT_FDCWD, __wl_tr (path, tbuf), 040000 /* O_DIRECTORY */ | WL_O_CLOEXEC, 0, 0, 0);
  if (fd < 0)
    return fd;
  long r = 0, n = 0;
  while (r == 0 && (n = WL_RAW (__NR_getdents64, fd, (long) ents, sizeof (ents), 0, 0, 0)) > 0)
    for (long off = 0; off < n;)
      {
	unsigned short reclen = *(unsigned short *) (ents + off + 16);
	const char *name = ents + off + 19;
	if (!(name[0] == '.' && (name[1] == '\0' || (name[1] == '.' && name[2] == '\0'))))
	  r = -EPERM;
	off += reclen;
      }
  WL_RAW (__NR_close, fd, 0, 0, 0, 0, 0);
  return n < 0 ? n : r;
}

/* Apps may not change the attributes of device nodes such as their terminals, which mean nothing here.  */
WL_NOINLINE long
__wl_chr_attr (long dirfd, long path, long flags, long r)
{
  long st[16];
  if (WL_RAW (__NR_newfstatat, dirfd, path, (long) st, flags & 0x1100 /* AT_SYMLINK_NOFOLLOW|AT_EMPTY_PATH */, 0, 0)
	== 0
      && (((unsigned int *) st)[4] & 0170000) == 0020000)
    return 0;
  return r;
}

#define WL_TCGETS 0x5401
#define WL_TCSETS 0x5402
#define WL_TCGETS2 0x802c542a
#define WL_TCSETS2 0x402c542b

WL_INLINE unsigned int
__wl_baud (unsigned int bits)
{
  static const unsigned int low[16] = { 0, 50, 75, 110, 134, 150, 200, 300, 600, 1200, 1800, 2400, 4800, 9600, 19200,
					38400 };
  static const unsigned int high[16] = { 0, 57600, 115200, 230400, 460800, 500000, 576000, 921600, 1000000, 1152000,
					 1500000, 2000000, 2500000, 3000000, 3500000, 4000000 };
  return (bits & 0010000) ? high[bits & 017] : low[bits & 017];
}

/* chown on the owner attribute, with the kernel's rules; the call itself still checks the path.  */
WL_NOINLINE long
__wl_chown (long nr, long *a)
{
  long dirfd = a[0], path = nr == __NR_fchownat ? a[1] : 0, flags = nr == __NR_fchownat ? a[4] : 0;
  unsigned int uid = nr == __NR_fchownat ? a[2] : a[1], gid = nr == __NR_fchownat ? a[3] : a[2];
  long r = nr == __NR_fchownat ? WL_RAW (__NR_fchownat, dirfd, path, -1, -1, flags, 0)
	   : WL_RAW (nr, dirfd, -1, -1, 0, 0, 0);
  if (r == -EACCES || r == -EPERM)
    return __wl_chr_attr (dirfd, path != 0 ? path : (long) "", path != 0 ? flags : 0x1000 /* AT_EMPTY_PATH */, r);
  if (r != 0)
    return r;
  unsigned int cur[2] = { 0, 0 };
  if (__wl_owner_xattr (0, dirfd, path, flags, cur) != sizeof (cur))
    cur[0] = cur[1] = 0;
  unsigned int owner[2] = { uid == (unsigned int) -1 ? cur[0] : uid, gid == (unsigned int) -1 ? cur[1] : gid };
  struct wl_cred *c = WL_CRED;
  if (!(c->cap[0][0] & 1 /* CAP_CHOWN */))
    {
      int member = owner[1] == c->gid[1];
      for (unsigned int i = 0; i < c->ngroups; i++)
	member |= owner[1] == c->groups[i];
      if (owner[0] != cur[0] || (owner[1] != cur[1] && (c->uid[1] != cur[0] || !member)))
	return -EPERM;
    }
  if (owner[0] == cur[0] && owner[1] == cur[1])
    return 0;
  /* symbolic links and files on other file systems cannot keep an owner */
  if (owner[0] == 0 && owner[1] == 0)
    __wl_owner_xattr (2, dirfd, path, flags, owner);
  else
    __wl_owner_xattr (1, dirfd, path, flags, owner);
  return 0;
}

/* The app's game controllers are sockets at /dev/input/event<N>, answered here as Xbox 360 evdev devices.  */
#define WL_INPUT_DEV WINLINUX_ROOT "/dev/input/event"

WL_INLINE int
__wl_input_path (const char *p)
{
  if (p == 0)
    return 0;
  for (long i = 0; i < (long) sizeof (WL_INPUT_DEV) - 1; i++)
    if (p[i] != WL_INPUT_DEV[i])
      return 0;
  return 1;
}

WL_INLINE unsigned int
__wl_input_minor (const char *p)
{
  unsigned int n = 0;
  for (p += sizeof (WL_INPUT_DEV) - 1; *p >= '0' && *p <= '9'; p++)
    n = n * 10 + *p - '0';
  return 64 + n;
}

WL_NOINLINE long
__wl_input_open (const char *path, long flags)
{
  struct wl_sockaddr_un sa;
  long n = __wl_len (path);
  if (n >= (long) sizeof (sa.sun_path))
    return -ENXIO;
  long fd = WL_RAW (__NR_socket, WL_AF_UNIX, 1 /* SOCK_STREAM */ | (flags & (WL_O_CLOEXEC | 04000 /* O_NONBLOCK */)),
		    0, 0, 0, 0);
  if (fd < 0)
    return fd;
  sa.sun_family = WL_AF_UNIX;
  __wl_copy (sa.sun_path, path, n + 1);
  long r = WL_RAW (__NR_connect, fd, (long) &sa, 2 + n + 1, 0, 0, 0);
  if (r < 0 && r != -EINPROGRESS)
    {
      WL_RAW (__NR_close, fd, 0, 0, 0, 0, 0);
      return -ENODEV;
    }
  return fd;
}

WL_NOINLINE int
__wl_input_fd (long fd)
{
  struct wl_sockaddr_un sa;
  unsigned int len = sizeof (sa);
  return WL_RAW (__NR_getpeername, fd, (long) &sa, (long) &len, 0, 0, 0) == 0 && sa.sun_family == WL_AF_UNIX
	 && len > sizeof (WL_INPUT_DEV) && __wl_input_path (sa.sun_path);
}

/* Fills an evdev bitmap of SIZE bytes, LEN at most, with CODES; returns the bytes written as the kernel does.  */
WL_INLINE long
__wl_input_bits (long arg, long len, const unsigned short *codes, int n, long size)
{
  unsigned char *p = (unsigned char *) arg;
  long out = len < size ? len : size;
  for (long i = 0; i < out; i++)
    p[i] = 0;
  for (int i = 0; i < n; i++)
    if (codes[i] / 8 < out)
      p[codes[i] / 8] |= 1 << (codes[i] % 8);
  return out;
}

WL_NOINLINE long
__wl_input_ioctl (long fd, unsigned long req, long arg)
{
  static const unsigned short types[] = { 0 /* EV_SYN */, 1 /* EV_KEY */, 3 /* EV_ABS */, 0x15 /* EV_FF */ };
  /* BTN_A, B, X, Y, TL, TR, SELECT, START, MODE, THUMBL, THUMBR */
  static const unsigned short keys[] = { 0x130, 0x131, 0x133, 0x134, 0x136, 0x137, 0x13a, 0x13b, 0x13c, 0x13d, 0x13e };
  /* ABS_X, Y, Z, RX, RY, RZ, HAT0X, HAT0Y */
  static const unsigned short axes[] = { 0, 1, 2, 3, 4, 5, 0x10, 0x11 };
  static const unsigned short effects[] = { 0x50 /* FF_RUMBLE */ };
  static const char name[] = "Microsoft X-Box 360 pad";
  static int next_effect;
  unsigned int nr = req & 0xff, size = (req >> 16) & 0x3fff;
  switch (nr)
    {
    case 0x01:			/* EVIOCGVERSION */
      *(int *) arg = 0x010001;
      return 0;
    case 0x02:			/* EVIOCGID */
      {
	unsigned short *id = (unsigned short *) arg;
	id[0] = 3 /* BUS_USB */;
	id[1] = 0x045e;
	id[2] = 0x028e;
	id[3] = 0x0114;
	return 0;
      }
    case 0x06:			/* EVIOCGNAME */
      {
	long n = size < sizeof (name) ? size : sizeof (name);
	__wl_copy ((char *) arg, name, n);
	return n;
      }
    case 0x07: case 0x08:	/* EVIOCGPHYS, EVIOCGUNIQ */
      return -ENOENT;
    case 0x09:			/* EVIOCGPROP */
      return __wl_input_bits (arg, size, 0, 0, 8);
    case 0x18:			/* EVIOCGKEY: nothing is held when it is opened */
      return __wl_input_bits (arg, size, 0, 0, 96);
    case 0x19: case 0x1a: case 0x1b:	/* EVIOCGLED, EVIOCGSND, EVIOCGSW */
      return __wl_input_bits (arg, size, 0, 0, 8);
    case 0x80:			/* EVIOCSFF: the app gets rumble effects (magnitudes, length) to play them later */
      {
	unsigned short *e = (unsigned short *) arg;
	if ((short) e[1] == -1)
	  e[1] = __atomic_fetch_add (&next_effect, 1, __ATOMIC_RELAXED) & 15;
	if (e[0] == 0x50)
	  {
	    long ev[3] = { e[8], e[9], 0 };
	    ((unsigned short *) ev)[8] = 0x15 /* EV_FF */;
	    ((unsigned short *) ev)[9] = 0x8000 | e[1];
	    ((int *) ev)[5] = e[5];
	    WL_RAW (__NR_sendto, fd, (long) ev, sizeof (ev), 0x4000 /* MSG_NOSIGNAL */, 0, 0);
	  }
	return 0;
      }
    case 0x84:			/* EVIOCGEFFECTS */
      *(int *) arg = 16;
      return 0;
    case 0x81: case 0x90: case 0x91: case 0x92: case 0x93: case 0xa0:	/* EVIOCRMFF, GRAB, REVOKE, masks, clock */
      return 0;
    }
  if (nr >= 0x20 && nr < 0x40)	/* EVIOCGBIT */
    switch (nr - 0x20)
      {
      case 0:
	return __wl_input_bits (arg, size, types, 4, 8);
      case 1:
	return __wl_input_bits (arg, size, keys, 11, 96);
      case 3:
	return __wl_input_bits (arg, size, axes, 8, 8);
      case 0x15:
	return __wl_input_bits (arg, size, effects, 1, 16);
      case 2: case 4: case 5: case 0x11: case 0x12:	/* EV_REL, EV_MSC, EV_SW, EV_LED, EV_SND */
	return __wl_input_bits (arg, size, 0, 0, 8);
      default:
	return -EINVAL;
      }
  if (nr >= 0x40 && nr < 0x80 && size >= 24)	/* EVIOCGABS: value, minimum, maximum, fuzz, flat, resolution */
    {
      int *abs = (int *) arg;
      unsigned int axis = nr - 0x40;
      for (int i = 0; i < 6; i++)
	abs[i] = 0;
      if (axis == 0 || axis == 1 || axis == 3 || axis == 4)
	{
	  abs[1] = -32768;
	  abs[2] = 32767;
	  abs[3] = 16;
	  abs[4] = 128;
	}
      else if (axis == 2 || axis == 5)
	abs[2] = 255;
      else if (axis == 0x10 || axis == 0x11)
	{
	  abs[1] = -1;
	  abs[2] = 1;
	}
      else
	return -EINVAL;
      return 0;
    }
  if (nr >= 0xc0)		/* EVIOCSABS */
    return 0;
  return -EINVAL;
}

/* Apps may only use the old termios ioctls, which glibc's termios2 ones (isatty too) are made with.  */
WL_NOINLINE int
__wl_termios2 (long *a, long *res)
{
  unsigned int req = a[1];
  if (req == WL_TCGETS2)
    {
      *res = WL_RAW (__NR_ioctl, a[0], WL_TCGETS, a[2], 0, 0, 0);
      if (*res == 0)
	{
	  unsigned int *t = (unsigned int *) a[2];
	  unsigned int out = t[2] & 0010017, in = (t[2] >> 16) & 0010017;
	  t[10] = __wl_baud (out);
	  t[9] = in != 0 ? __wl_baud (in) : t[10];
	}
      return 1;
    }
  if (req >= WL_TCSETS2 && req <= WL_TCSETS2 + 2)
    {
      *res = WL_RAW (__NR_ioctl, a[0], WL_TCSETS + (req - WL_TCSETS2), a[2], 0, 0, 0);
      return 1;
    }
  return 0;
}

/* Calls the app seccomp policy traps that have an allowed equivalent are made through that one.  */
WL_INLINE long
__wl_remap (long nr, long *a)
{
  if (nr == __NR_accept)
    {
      a[3] = 0;
      return __NR_accept4;
    }
  return nr;
}

/* Rewrites the arguments of a hooked call.  Returns 1 when the call is answered without the kernel (result in *RES).  */
WL_INLINE int
__wl_pre (long nr, long *a, struct wl_bufs *b, long *res)
{
  switch (nr)
    {
    case __NR_getuid: case __NR_geteuid: case __NR_getgid: case __NR_getegid:
    case __NR_setfsuid: case __NR_setfsgid: case __NR_getresuid: case __NR_getresgid:
    case __NR_setuid: case __NR_setgid: case __NR_setreuid: case __NR_setregid:
    case __NR_setresuid: case __NR_setresgid: case __NR_setgroups: case __NR_getgroups:
      *res = __wl_cred_call (nr, a);
      return 1;
    case __NR_set_robust_list:
      *res = 0;
      return 1;
    case __NR_ioctl:
      if (((a[1] >> 8) & 0xff) == 'E' && __wl_input_fd (a[0]))
	{
	  *res = __wl_input_ioctl (a[0], a[1], a[2]);
	  return 1;
	}
      return __wl_termios2 (a, res);
    case __NR_capset:
      *res = __wl_capset (a[0], a[1]);
      return 1;
#if defined __NR_prctl && IS_IN (libc)
    case __NR_prctl:
      /* non-dumpable processes get /proc entries apps cannot see, which breaks SO_PEERCRED lookups */
      if (a[0] == 4 /* PR_SET_DUMPABLE */ && (unsigned long) a[1] <= 1)
	{
	  __wl_nodump = a[1] == 0;
	  *res = 0;
	  return 1;
	}
      if (a[0] == 3 /* PR_GET_DUMPABLE */)
	{
	  *res = !__wl_nodump;
	  return 1;
	}
      return 0;
#endif
#if IS_IN (libc)
    case __NR_rt_sigaction:
      /* the handler for the app seccomp policy stays installed; the program's action is kept for it to run */
      if (a[0] != 31 /* SIGSYS */ || !__wl_sigsys_installed || a[3] != sizeof (long))
	return 0;
      for (int i = 0; i < 4; i++)
	{
	  long v = a[1] ? ((const long *) a[1])[i] : 0;
	  if (a[2])
	    ((long *) a[2])[i] = __wl_sigsys_action[i];
	  if (a[1])
	    __wl_sigsys_action[i] = v;
	}
      *res = 0;
      return 1;
#endif
    case __NR_rseq: case __NR_pkey_alloc:
#ifdef __NR_map_shadow_stack
    case __NR_map_shadow_stack:
#endif
#ifdef __NR_futex_waitv
    case __NR_futex_waitv:
#endif
      *res = -ENOSYS;
      return 1;
    case __NR_chroot:
      *res = __wl_chroot (a[0]);
      return 1;
    case __NR_mount: case __NR_umount2:
      *res = -EPERM;
      return 1;
#ifdef __NR_fchown
    case __NR_fchown:
      *res = __wl_chown (nr, a);
      return 1;
#endif
    case __NR_fchownat:
      a[1] = __wl_tr (a[1], b->p0);
      *res = __wl_chown (nr, a);
      return 1;
#ifdef __NR_renameat
    case __NR_renameat:
#endif
    case __NR_renameat2:
    case __NR_linkat:
      a[1] = __wl_tr (a[1], b->p0);
      a[3] = __wl_tr (a[3], b->p1);
      return 0;
    case __NR_symlinkat:
      a[0] = __wl_tr (a[0], b->p0);
      a[2] = __wl_tr (a[2], b->p1);
      return 0;
    case __NR_chdir: case __NR_statfs: case __NR_truncate: case __NR_execve:
#ifdef __NR_getxattr
    case __NR_getxattr: case __NR_lgetxattr: case __NR_setxattr: case __NR_lsetxattr:
    case __NR_listxattr: case __NR_llistxattr: case __NR_removexattr: case __NR_lremovexattr:
#endif
      a[0] = __wl_tr (a[0], b->p0);
      return 0;
    case __NR_bind: case __NR_connect:
      if (__wl_nl_find (a[0]) != 0)
	{
	  *res = 0;
	  return 1;
	}
      a[1] = __wl_tr_sockaddr (a[1], &a[2], &b->sa);
      return 0;
    case __NR_sendto:
      {
	struct wl_nl *s = __wl_nl_find (a[0]);
	if (s != 0)
	  {
	    *res = __wl_nl_send (s, (const char *) a[1], a[2]);
	    return 1;
	  }
	a[4] = __wl_tr_sockaddr (a[4], &a[5], &b->sa);
	return 0;
      }
    /* netlink requests can also be written to the socket */
    case __NR_write:
      {
	struct wl_nl *s = __wl_nl_find (a[0]);
	/* the kernel checks the buffer even for no bytes; x86_64 programs under box64 may pass one past this 39-bit address space */
	if (a[2] == 0)
	  a[1] = (long) b;
	if (s == 0)
	  return 0;
	*res = __wl_nl_send (s, (const char *) a[1], a[2]);
	return 1;
      }
    case __NR_writev:
      {
	struct wl_nl *s = __wl_nl_find (a[0]);
	if (s == 0)
	  return 0;
	long m[4] = { 0, 0, a[1], a[2] };	/* a msghdr: name, its length, iov, iov count */
	*res = __wl_nl_sendmsg (s, m);
	return 1;
      }
    case __NR_getsockname:
      {
	struct wl_nl *s = __wl_nl_find (a[0]);
	if (s == 0)
	  return 0;
	__wl_nl_addr (a[1], a[2], __wl_nl_port (s));
	*res = 0;
	return 1;
      }
    case __NR_close:
      {
	struct wl_nl *s = __wl_nl_find (a[0]);
	if (s != 0)
	  __wl_nl_close (s);
	__wl_standin_close (a[0]);
	return 0;
      }
    case __NR_lseek:
      if (a[1] == 0 && a[2] == 0 /* SEEK_SET */)
	__wl_standin_rewind (a[0]);
      return 0;
    case __NR_sendmsg:
      {
	const long *m = (const long *) a[1];
	if (m == 0)
	  return 0;
	struct wl_nl *s = __wl_nl_find (a[0]);
	if (s != 0)
	  {
	    *res = __wl_nl_sendmsg (s, m);
	    return 1;
	  }
	long len = (unsigned int) m[1];
	long name = m[0] != 0 ? __wl_tr_sockaddr (m[0], &len, &b->sa) : 0;
	/* the kernel accepts only the real ids in sent credentials, programs send their virtual ones */
	unsigned int *cred = __wl_cmsg_cred (m[4], m[5]);
	unsigned int uid = WL_RAW (__NR_getuid, 0, 0, 0, 0, 0, 0), gid = WL_RAW (__NR_getgid, 0, 0, 0, 0, 0, 0);
	int real_cred = cred != 0 && m[5] <= (long) sizeof (b->cm) && (cred[1] != uid || cred[2] != gid);
	if (name != m[0] || real_cred)
	  {
	    for (int i = 0; i < 7; i++)
	      b->mh[i] = m[i];
	    b->mh[0] = name;
	    b->mh[1] = len;
	    if (real_cred)
	      {
		__wl_copy ((char *) b->cm, (const char *) m[4], m[5]);
		cred = (unsigned int *) ((char *) b->cm + ((char *) cred - (char *) m[4]));
		cred[1] = uid;
		cred[2] = gid;
		b->mh[4] = (long) b->cm;
	      }
	    a[1] = (long) b->mh;
	  }
	return 0;
      }
    case __NR_socket:
      /* apps may not open the audit socket; answer as a kernel without audit does, which tools accept */
      if (a[0] == WL_AF_NETLINK && a[2] == WL_NETLINK_AUDIT)
	{
	  *res = -EPROTONOSUPPORT;
	  return 1;
	}
#if IS_IN (libc)
      if (a[0] == WL_AF_NETLINK && a[2] == 0 /* NETLINK_ROUTE */)
	{
	  *res = __wl_nl_socket (a[1]);
	  return 1;
	}
#endif
      return 0;
    case __NR_recvmsg: case __NR_recvfrom:
      if (__wl_nl_find (a[0]) != 0)
	{
	  /* the socket pair has no address and zeroes its length: give the kernel's, in the size the program passed */
	  long name = nr == __NR_recvmsg ? (a[1] != 0 ? ((long *) a[1])[0] : 0) : a[4];
	  unsigned int *len = nr == __NR_recvmsg ? (a[1] != 0 ? (unsigned int *) &((long *) a[1])[1] : 0) : (unsigned int *) a[5];
	  unsigned int size = name != 0 && len != 0 ? *len : 0;
	  *res = WL_RAW (nr, a[0], a[1], a[2], a[3], nr == __NR_recvmsg ? a[4] : 0, nr == __NR_recvmsg ? a[5] : 0);
	  if (*res >= 0 && size != 0)
	    {
	      *len = size;
	      __wl_nl_addr (name, (long) len, 0);
	    }
	  return 1;
	}
      return 0;
    case __NR_getcwd: case __NR_accept4: case __NR_capget: case __NR_getsockopt:
    case __NR_getpeername: case __NR_flistxattr:
#ifdef __NR_fstat
    case __NR_fstat:
#endif
      return 0;
    case __NR_unlinkat:
      a[1] = __wl_tr (a[1], b->p0);
      __wl_link_drop (a[0], a[1]);
      return 0;
    case __NR_openat:
      a[1] = __wl_tr (a[1], b->p0);
      if (a[2] & (0100 /* O_CREAT */ | 020000000 /* __O_TMPFILE */))
	a[3] |= 0600;
      return 0;
    case __NR_mkdirat: case __NR_mknodat: case __NR_fchmodat:
#ifdef __NR_fchmodat2
    case __NR_fchmodat2:
#endif
      a[1] = __wl_tr (a[1], b->p0);
      a[2] |= nr == __NR_mkdirat ? 0700 : 0600;
      return 0;
#ifdef __NR_fchmod
    case __NR_fchmod:
      a[1] |= 0600;
      return 0;
#endif
    default:
      /* the remaining calls take (dirfd, path, ...) */
      a[1] = __wl_tr (a[1], b->p0);
      return 0;
    }
}

WL_INLINE long
__wl_post (long nr, long *a, long r)
{
  if (r == -EACCES)
    switch (nr)
      {
      case __NR_openat: case __NR_mkdirat: case __NR_mknodat: case __NR_unlinkat: case __NR_renameat2:
#ifdef __NR_renameat
      case __NR_renameat:
#endif
      case __NR_symlinkat: case __NR_faccessat: case __NR_utimensat: case __NR_newfstatat: case __NR_statx:
#ifdef __NR_faccessat2
      case __NR_faccessat2:
#endif
	r = __wl_dac_retry (nr, a, r);
	break;
      }
  switch (nr)
    {
    case __NR_getcwd:
      return r > 0 ? __wl_strip ((char *) a[0], r, 1) : r;
    case __NR_readlinkat:
      return r > 0 ? __wl_strip ((char *) a[2], r, 0) : r;
    case __NR_newfstatat:
      if (r == -EACCES && a[1] != 0)
	r = __wl_proc_fake_stat ((const char *) a[1], nr, a[2], r);
      if (r == 0)
	{
	  __wl_owner (a[0], a[1], a[3], (unsigned int *) (a[2] + 24), (unsigned int *) (a[2] + 28));
	  *(unsigned int *) (a[2] + 20) += __wl_link_extra (*(unsigned long *) (a[2] + 8));
	  if ((*(unsigned int *) (a[2] + 16) & 0170000) == 0140000 && __wl_input_path ((const char *) a[1]))
	    {
	      *(unsigned int *) (a[2] + 16) ^= 0140000 ^ 0020000;
	      *(unsigned long *) (a[2] + 32) = (13 << 8) | __wl_input_minor ((const char *) a[1]);
	    }
	}
      return r;
#ifdef __NR_fstat
    case __NR_fstat:
      if (r == 0)
	{
	  __wl_owner (a[0], 0, 0, (unsigned int *) (a[1] + 24), (unsigned int *) (a[1] + 28));
	  *(unsigned int *) (a[1] + 20) += __wl_link_extra (*(unsigned long *) (a[1] + 8));
	}
      return r;
#endif
    case __NR_statx:
      if (r == -EACCES && a[1] != 0)
	r = __wl_proc_fake_stat ((const char *) a[1], nr, a[4], r);
      if (r == 0)
	{
	  __wl_owner (a[0], a[1], a[2], (unsigned int *) (a[4] + 20), (unsigned int *) (a[4] + 24));
	  *(unsigned int *) (a[4] + 16) += __wl_link_extra (*(unsigned long *) (a[4] + 32));
	  if ((*(unsigned short *) (a[4] + 28) & 0170000) == 0140000 && __wl_input_path ((const char *) a[1]))
	    {
	      *(unsigned short *) (a[4] + 28) ^= 0140000 ^ 0020000;
	      *(unsigned int *) (a[4] + 128) = 13;
	      *(unsigned int *) (a[4] + 132) = __wl_input_minor ((const char *) a[1]);
	    }
	}
      return r;
    case __NR_linkat:
      if (r == -EPERM || r == -EACCES)
	{
	  r = __wl_copy_file (a[0], a[1], a[2], a[3]);
	  if (r == 0)
	    __wl_link_add (__wl_ino_of (a[0], a[1], 0), __wl_ino_of (a[2], a[3], 0x100 /* AT_SYMLINK_NOFOLLOW */));
	}
      return r;
    case __NR_fchmodat:
      return r == -EACCES || r == -EPERM ? __wl_chr_attr (a[0], a[1], 0, r) : r;
#ifdef __NR_fchmodat2
    case __NR_fchmodat2:
      return r == -EACCES || r == -EPERM ? __wl_chr_attr (a[0], a[1], a[3], r) : r;
#endif
    case __NR_mkdirat: case __NR_mknodat:
      if (r == 0)
	__wl_owner_new (a[0], a[1], 0);
      return r;
    case __NR_listxattr: case __NR_llistxattr: case __NR_flistxattr:
      return __wl_xattr_list ((char *) a[1], r);
    case __NR_capget:
      if (r == 0)
	__wl_capget (a[0], a[1]);
      return r;
    case __NR_getsockname: case __NR_getpeername:
      if (r == 0)
	__wl_strip_sockaddr (a[1], a[2]);
      return r;
    case __NR_recvmsg:
      if (r >= 0 && a[1] != 0)
	{
	  /* received credentials, as SO_PEERCRED gives them */
	  unsigned int *cred = __wl_cmsg_cred (((long *) a[1])[4], ((long *) a[1])[5]);
	  if (cred != 0 && cred[1] == (unsigned int) WL_RAW (__NR_getuid, 0, 0, 0, 0, 0, 0))
	    __wl_reg_lookup ((int) cred[0], cred + 1, cred + 2);
	}
      return r;
    case __NR_getsockopt:
      /* SO_PEERCRED: a peer of this app is one of its processes, with that process's virtual ids */
      if (r == 0 && a[1] == 1 /* SOL_SOCKET */ && a[2] == 17 /* SO_PEERCRED */ && a[3] != 0
	  && ((unsigned int *) a[3])[1] == (unsigned int) WL_RAW (__NR_getuid, 0, 0, 0, 0, 0, 0))
	__wl_reg_lookup (((int *) a[3])[0], (unsigned int *) a[3] + 1, (unsigned int *) a[3] + 2);
      /* SO_TYPE, SO_PROTOCOL, SO_DOMAIN of an emulated netlink socket */
      if (r == 0 && a[1] == 1 && (a[2] == 3 || a[2] == 38 || a[2] == 39) && a[3] != 0 && __wl_nl_find (a[0]) != 0)
	*(int *) a[3] = a[2] == 3 ? 3 /* SOCK_RAW */ : a[2] == 38 ? 0 /* NETLINK_ROUTE */ : WL_AF_NETLINK;
      return r;
    case __NR_openat:
      if (r == -ENXIO && __wl_input_path ((const char *) a[1]))
	return __wl_input_open ((const char *) a[1], a[2]);
      if (a[1] != 0 && ((const char *) a[1])[0] == '/' && ((const char *) a[1])[1] == 'p')
	{
	  long pid = __wl_proc_pid_file ((const char *) a[1], "cgroup");
	  if (pid >= 0)
	    return __wl_proc_cgroup (pid, a[2], r);
	}
      if (r == -EACCES && a[1] != 0)
	return __wl_proc_fake ((const char *) a[1], a[2], r, 1);
      if (r >= 0 && a[1] != 0 && ((const char *) a[1])[0] == '/' && ((const char *) a[1])[1] == 'p')
	{
	  long pid = __wl_status_pid ((const char *) a[1]);
	  if (pid >= 0)
	    return __wl_proc_status (pid, a[2], r);
	}
      if (r >= 0 && a[1] != 0 && (int) a[0] >= 0 && __wl_streq ((const char *) a[1], "status"))
	{
	  /* status relative to an open /proc/<pid> directory (procps) */
	  char link[32], dir[64];
	  *__wl_put_num (__wl_put_str (link, "/proc/self/fd/"), (int) a[0]) = '\0';
	  long n = WL_RAW (__NR_readlinkat, WL_AT_FDCWD, (long) link, (long) dir, sizeof (dir) - 8, 0, 0);
	  if (n > 0)
	    {
	      *__wl_put_str (dir + n, "/status") = '\0';
	      long pid = __wl_status_pid (dir);
	      if (pid >= 0)
		return __wl_proc_status (pid, a[2], r);
	    }
	}
      return r;
    default:
      return r;
    }
}

WL_NOINLINE long
__wl_syscall (long nr, long a0, long a1, long a2, long a3, long a4, long a5)
{
  struct wl_bufs b;
  long a[6] = { a0, a1, a2, a3, a4, a5 };
  long res;
  nr = __wl_remap (nr, a);
  if (__wl_pre (nr, a, &b, &res))
    return res;
  if (__wl_creates (nr, a))
    return __wl_post (nr, a, __wl_open_new (a));
  return __wl_post (nr, a, WL_RAW (nr, a[0], a[1], a[2], a[3], a[4], a[5]));
}

#define __WL_CALL_0(n, ...) __wl_syscall (n, 0, 0, 0, 0, 0, 0)
#define __WL_CALL_1(n, a) __wl_syscall (n, (long) (a), 0, 0, 0, 0, 0)
#define __WL_CALL_2(n, a, b) __wl_syscall (n, (long) (a), (long) (b), 0, 0, 0, 0)
#define __WL_CALL_3(n, a, b, c) __wl_syscall (n, (long) (a), (long) (b), (long) (c), 0, 0, 0)
#define __WL_CALL_4(n, a, b, c, d) __wl_syscall (n, (long) (a), (long) (b), (long) (c), (long) (d), 0, 0)
#define __WL_CALL_5(n, a, b, c, d, e) \
  __wl_syscall (n, (long) (a), (long) (b), (long) (c), (long) (d), (long) (e), 0)
#define __WL_CALL_6(n, a, b, c, d, e, f) \
  __wl_syscall (n, (long) (a), (long) (b), (long) (c), (long) (d), (long) (e), (long) (f))
#define __WL_CALL_7(n, a, b, c, d, e, f, g) INTERNAL_SYSCALL_RAW (n, 7, a, b, c, d, e, f, g)

#define __WL_SYSCALL(number, nr, args...) \
  (__wl_hooked (number) ? __WL_CALL_##nr (number, args) : INTERNAL_SYSCALL_RAW (number, nr, args))

#endif /* !__ASSEMBLER__ */
#endif /* winlinux.h */
