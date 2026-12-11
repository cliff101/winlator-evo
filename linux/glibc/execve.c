/* execve that resolves #! itself, fixes PT_INTERP, runs x86_64 programs with box64 and passes on credentials.  */

#include <errno.h>
#include <unistd.h>
#include <sysdep.h>

#define WL_O_RDONLY 0
#define WL_O_RDWR 2
#define WL_O_CLOEXEC 02000000
#define WL_EM_AARCH64 183
#define WL_EM_X86_64 62
#define WL_BOX64 "/usr/bin/box64"
#define WL_PT_INTERP 3
#define WL_MAX_SCRIPT_DEPTH 4
#define WL_SANDBOX_HELPER "chrome-sandbox"
#define WL_NO_SANDBOX "--no-sandbox"
#define WL_RUN_AS_NODE "ELECTRON_RUN_AS_NODE="

static unsigned long
wl_u64 (const unsigned char *p)
{
  unsigned long v = 0;
  for (int i = 7; i >= 0; i--)
    v = (v << 8) | p[i];
  return v;
}

static unsigned int
wl_u16 (const unsigned char *p)
{
  return p[0] | (p[1] << 8);
}

static int
wl_std_interp (const char *s, long n)
{
  static const char std[][32] = { "/lib/ld-linux-aarch64.so.1", "/lib64/ld-linux-aarch64.so.1",
				  "/usr/lib/ld-linux-aarch64.so.1" };
  for (unsigned int k = 0; k < sizeof (std) / sizeof (std[0]); k++)
    {
      long i = 0;
      while (i < n && std[k][i] != '\0' && s[i] == std[k][i])
	i++;
      if (std[k][i] == '\0' && (i == n || s[i] == '\0'))
	return 1;
    }
  return 0;
}

/* Opened for writing only to rewrite: another process starting the program would get ETXTBSY.  */
static void
wl_fix_interp (long path)
{
  long fd = WL_RAW (__NR_openat, WL_AT_FDCWD, path, WL_O_RDONLY | WL_O_CLOEXEC, 0, 0, 0);
  if (fd < 0)
    return;
  unsigned char eh[64];
  if (WL_RAW (__NR_pread64, fd, (long) eh, sizeof (eh), 0, 0, 0) == sizeof (eh) && eh[0] == 0x7f && eh[1] == 'E'
      && eh[2] == 'L' && eh[3] == 'F' && eh[4] == 2 && wl_u16 (eh + 18) == WL_EM_AARCH64)
    {
      unsigned long phoff = wl_u64 (eh + 32);
      unsigned int phentsize = wl_u16 (eh + 54), phnum = wl_u16 (eh + 56);
      for (unsigned int i = 0; i < phnum && i < 64; i++)
	{
	  unsigned char ph[56];
	  if (WL_RAW (__NR_pread64, fd, (long) ph, sizeof (ph), phoff + i * phentsize, 0, 0) != sizeof (ph))
	    break;
	  if ((ph[0] | (ph[1] << 8) | (ph[2] << 16) | ((unsigned int) ph[3] << 24)) != WL_PT_INTERP)
	    continue;
	  unsigned long off = wl_u64 (ph + 8), size = wl_u64 (ph + 32);
	  char cur[64];
	  if (size <= sizeof (cur) && size >= sizeof (WINLINUX_SHORT_INTERP)
	      && WL_RAW (__NR_pread64, fd, (long) cur, size, off, 0, 0) == (long) size && wl_std_interp (cur, size))
	    {
	      char repl[64] = { 0 };
	      __wl_copy (repl, WINLINUX_SHORT_INTERP, sizeof (WINLINUX_SHORT_INTERP));
	      long wfd = WL_RAW (__NR_openat, WL_AT_FDCWD, path, WL_O_RDWR | WL_O_CLOEXEC, 0, 0, 0);
	      if (wfd >= 0)
		{
		  long st[16];
		  unsigned int mode = WL_RAW (__NR_fstat, wfd, (long) st, 0, 0, 0, 0) == 0 ? ((unsigned int *) st)[4] : 0;
		  WL_RAW (__NR_pwrite64, wfd, (long) repl, size, off, 0, 0);
		  /* the write cleared the set-user-ID and set-group-ID bits */
		  if (mode & 06000)
		    WL_RAW (__NR_fchmod, wfd, mode & 07777, 0, 0, 0, 0);
		  WL_RAW (__NR_close, wfd, 0, 0, 0, 0, 0);
		}
	    }
	  break;
	}
    }
  WL_RAW (__NR_close, fd, 0, 0, 0, 0, 0);
}

static int
wl_starts (const char *s, const char *pre)
{
  while (*pre != '\0')
    if (*s++ != *pre++)
      return 0;
  return 1;
}

/* Chromium and Electron programs next to their sandbox helper: the sandbox needs namespaces or a real set-user-ID root.  */
static int
wl_sandbox_unusable (long tpath, char *const argv[], char *const envp[])
{
  const char *p = (const char *) tpath, *base = p;
  for (const char *s = p; *s != '\0'; s++)
    if (*s == '/')
      base = s + 1;
  long n = __wl_len (base);
  if (__wl_streq (base, WL_SANDBOX_HELPER) || __wl_streq (base, "chrome-management-service")
      || (n >= 16 && __wl_streq (base + n - 16, "crashpad_handler")))
    return 0;
  for (int i = 0; argv[i] != 0; i++)
    if (wl_starts (argv[i], "--type=") || __wl_streq (argv[i], WL_NO_SANDBOX))
      return 0;
  for (int i = 0; envp != 0 && envp[i] != 0; i++)
    if (wl_starts (envp[i], WL_RUN_AS_NODE) && envp[i][sizeof (WL_RUN_AS_NODE) - 1] != '\0')
      return 0;
  char buf[WL_BUF];
  long dir = base - p;
  if (dir + (long) sizeof (WL_SANDBOX_HELPER) > (long) sizeof (buf))
    return 0;
  __wl_copy (buf, p, dir);
  __wl_copy (buf + dir, WL_SANDBOX_HELPER, sizeof (WL_SANDBOX_HELPER));
  return WL_RAW (__NR_faccessat, WL_AT_FDCWD, (long) buf, 0 /* F_OK */, 0, 0, 0) == 0;
}

/* Gecko's children refuse shared memory without seals, which the parent makes in /dev/shm because Android forbids
   reopening a memfd; its sandboxes other than the content one (which setup.sh lets through by prefs) cannot work here:
   their brokers check untranslated paths and their seccomp filters refuse the calls made for virtual file owners.  */
static const char *const wl_gecko_env[] = { "MOZ_SHM_NO_SEALS=1", "MOZ_DISABLE_RDD_SANDBOX=1",
					    "MOZ_DISABLE_SOCKET_PROCESS_SANDBOX=1", "MOZ_DISABLE_GMP_SANDBOX=1",
					    "MOZ_DISABLE_UTILITY_SANDBOX=1" };
#define WL_GECKO_LIB "libxul.so"
#define WL_GECKO_ENV_COUNT (sizeof (wl_gecko_env) / sizeof (wl_gecko_env[0]))

/* Gecko programs (Firefox, Thunderbird...) have their engine library next to them, often behind a link.  */
static int
wl_is_gecko (long tpath)
{
  char buf[WL_BUF], link[WL_BUF];
  long n = __wl_len ((const char *) tpath);
  if (n >= (long) sizeof (buf))
    return 0;
  __wl_copy (buf, (const char *) tpath, n + 1);
  for (int i = 0; i < 8; i++)
    {
      long r = WL_RAW (__NR_readlinkat, WL_AT_FDCWD, (long) buf, (long) link, sizeof (link) - 1, 0, 0);
      if (r <= 0)
	break;
      link[r] = '\0';
      long dir = 0;
      if (link[0] != '/')
	for (long k = 0; buf[k] != '\0'; k++)
	  if (buf[k] == '/')
	    dir = k + 1;
      if (dir + r >= (long) sizeof (buf))
	return 0;
      __wl_copy (buf + dir, link, r + 1);
    }
  long dir = 0;
  for (long k = 0; buf[k] != '\0'; k++)
    if (buf[k] == '/')
      dir = k + 1;
  if (dir + (long) sizeof (WL_GECKO_LIB) > (long) sizeof (buf))
    return 0;
  __wl_copy (buf + dir, WL_GECKO_LIB, sizeof (WL_GECKO_LIB));
  return WL_RAW (__NR_faccessat, WL_AT_FDCWD, (long) buf, 0 /* F_OK */, 0, 0, 0) == 0;
}

static int
wl_env_has (char *const envp[], int n, const char *var)
{
  for (int i = 0; i < n; i++)
    {
      const char *a = envp[i], *b = var;
      while (*b != '=' && *a == *b)
	a++, b++;
      if (*b == '=' && *a == '=')
	return 1;
    }
  return 0;
}

static int wl_execve (const char *path, char *const argv[], char *const envp[], int depth);

/* Runs PATH through INTERP (with an optional single ARG), as the kernel does for #! scripts.  */
static int
wl_exec_via (const char *interp, const char *arg, const char *path, char *const argv[], char *const envp[], int depth)
{
  int argc = 0;
  while (argv != 0 && argv[argc] != 0)
    argc++;
  char *nargv[argc + 3];
  int k = 0;
  nargv[k++] = (char *) interp;
  if (arg != 0)
    nargv[k++] = (char *) arg;
  nargv[k++] = (char *) path;
  for (int i = 1; i < argc; i++)
    nargv[k++] = argv[i];
  nargv[k] = 0;
  return wl_execve (interp, nargv, envp, depth + 1);
}

static int
wl_box64_present (void)
{
  char buf[WL_BUF];
  return WL_RAW (__NR_faccessat, WL_AT_FDCWD, __wl_tr ((long) WL_BOX64, buf), 1 /* X_OK */, 0, 0, 0) == 0;
}

static int
wl_is_cred_var (const char *s)
{
  static const char var[] = WL_CRED_VAR;
  for (int i = 0; var[i] != '\0'; i++)
    if (s[i] != var[i])
      return 0;
  return 1;
}

/* WINLINUX_CRED for the new program after its set-user-ID and set-group-ID bits, NULL for plain root.  */
static const char *
wl_cred_var (long tpath, char *buf)
{
  struct wl_cred c = __wl_cred;
  long st[16];
  if (WL_RAW (__NR_newfstatat, WL_AT_FDCWD, tpath, (long) st, 0, 0, 0) == 0)
    {
      unsigned int mode = ((unsigned int *) st)[4];
      unsigned int uid = ((unsigned int *) st)[6], gid = ((unsigned int *) st)[7];
      __wl_owner (WL_AT_FDCWD, tpath, 0, &uid, &gid);
      if (mode & 04000)
	c.uid[1] = uid;
      if ((mode & 02010) == 02010)
	c.gid[1] = gid;
    }
  c.uid[2] = c.uid[1];
  c.gid[2] = c.gid[1];
  int root = c.ngroups == 1 && c.groups[0] == 0;
  for (int i = 0; i < 3; i++)
    root &= c.uid[i] == 0 && c.gid[i] == 0;
  if (root)
    return 0;
  char *d = __wl_put_str (buf, WL_CRED_VAR);
  for (int i = 0; i < 6; i++)
    {
      d = __wl_put_num (d, i < 3 ? c.uid[i] : c.gid[i - 3]);
      *d++ = ',';
    }
  for (unsigned int i = 0; i < c.ngroups; i++)
    {
      if (i != 0)
	*d++ = ':';
      d = __wl_put_num (d, c.groups[i]);
    }
  *d = '\0';
  return buf;
}

static int
wl_execve (const char *path, char *const argv[], char *const envp[], int depth)
{
  char tbuf[WL_BUF];
  char line[257];
  long t = __wl_tr ((long) path, tbuf);
  int argc = 0;
  while (argv != 0 && argv[argc] != 0)
    argc++;
  char *nargv[argc + 2];
  int gecko = 0;
  long fd = WL_RAW (__NR_openat, WL_AT_FDCWD, t, WL_O_RDONLY | WL_O_CLOEXEC, 0, 0, 0);
  if (fd >= 0)
    {
      long n = WL_RAW (__NR_read, fd, (long) line, sizeof (line) - 1, 0, 0, 0);
      WL_RAW (__NR_close, fd, 0, 0, 0, 0, 0);
      if (n > 2 && line[0] == '#' && line[1] == '!' && depth < WL_MAX_SCRIPT_DEPTH)
	{
	  line[n] = '\0';
	  char *p = line + 2;
	  while (*p == ' ' || *p == '\t')
	    p++;
	  char *interp = p;
	  while (*p != '\0' && *p != ' ' && *p != '\t' && *p != '\n')
	    p++;
	  char *arg = 0;
	  if (*p != '\0' && *p != '\n')
	    {
	      *p++ = '\0';
	      while (*p == ' ' || *p == '\t')
		p++;
	      arg = p;
	      while (*p != '\0' && *p != '\n')
		p++;
	      char *end = p;
	      while (end > arg && (end[-1] == ' ' || end[-1] == '\t'))
		end--;
	      *end = '\0';
	      if (*arg == '\0')
		arg = 0;
	    }
	  *p = '\0';
	  if (*interp != '\0')
	    return wl_exec_via (interp, arg, path, argv, envp, depth);
	}
      else if (n >= 20 && line[0] == 0x7f && line[1] == 'E' && line[2] == 'L' && line[3] == 'F')
	{
	  if (argc > 0 && wl_sandbox_unusable (t, argv, envp))
	    {
	      nargv[0] = argv[0];
	      nargv[1] = (char *) WL_NO_SANDBOX;
	      for (int i = 1; i <= argc; i++)
		nargv[i + 1] = argv[i];
	      argv = nargv;
	    }
	  if (wl_u16 ((const unsigned char *) line + 18) == WL_EM_X86_64)
	    {
	      if (depth < WL_MAX_SCRIPT_DEPTH && wl_box64_present ())
		return wl_exec_via (WL_BOX64, 0, path, argv, envp, depth);
	    }
	  else
	    {
	      wl_fix_interp (t);
	      gecko = wl_is_gecko (t);
	    }
	}
    }
  char cbuf[1024];
  const char *cvar = wl_cred_var (t, cbuf);
  int n = 0;
  while (envp != 0 && envp[n] != 0)
    n++;
  char *nenv[n + 2 + WL_GECKO_ENV_COUNT];
  int k = 0;
  for (int i = 0; i < n; i++)
    if (!wl_is_cred_var (envp[i]))
      nenv[k++] = envp[i];
  if (cvar != 0)
    nenv[k++] = (char *) cvar;
  for (unsigned int i = 0; gecko && i < WL_GECKO_ENV_COUNT; i++)
    if (!wl_env_has (envp, n, wl_gecko_env[i]))
      nenv[k++] = (char *) wl_gecko_env[i];
  nenv[k] = 0;
  long r = WL_RAW (__NR_execve, t, (long) argv, (long) nenv, 0, 0, 0);
  /* another process may be rewriting the same program's PT_INTERP at this moment */
  for (int i = 0; r == -ETXTBSY && i < 50; i++)
    {
      long ts[2] = { 0, 2000000 };
      WL_RAW (__NR_nanosleep, (long) ts, 0, 0, 0, 0, 0);
      r = WL_RAW (__NR_execve, t, (long) argv, (long) nenv, 0, 0, 0);
    }
  return INLINE_SYSCALL_ERROR_RETURN_VALUE (-r);
}

int
__execve (const char *path, char *const argv[], char *const envp[])
{
  return wl_execve (path, argv, envp, 0);
}
hidden_def (__execve)
weak_alias (__execve, execve)
hidden_weak (execve)
