/* syscall() through the winlinux layer, and the layer's process-wide state.  */

#include <stdarg.h>
#include <errno.h>
#include <unistd.h>
#include <sysdep.h>

long int
syscall (long int number, ...)
{
  va_list ap;
  va_start (ap, number);
  long a0 = va_arg (ap, long), a1 = va_arg (ap, long), a2 = va_arg (ap, long);
  long a3 = va_arg (ap, long), a4 = va_arg (ap, long), a5 = va_arg (ap, long), a6 = va_arg (ap, long);
  va_end (ap);
  unsigned int nr = number;
  long r = __wl_hooked (nr) ? __wl_syscall (nr, a0, a1, a2, a3, a4, a5)
			    : INTERNAL_SYSCALL_RAW (nr, 7, a0, a1, a2, a3, a4, a5, a6);
  if ((unsigned long int) r > -4096UL)
    {
      __set_errno (-r);
      return -1;
    }
  return r;
}

#if IS_IN (libc)
unsigned long __wl_link_pairs[WL_LINK_PAIRS][2];

struct wl_cred __wl_cred = WL_CRED_ROOT;
int __wl_nodump;
long __wl_sigsys_action[4];
int __wl_sigsys_installed;
struct wl_nl __wl_nl[WL_NL_MAX];
struct wl_cpu_time __wl_cpu_times[WL_MAX_CPUS];
int __wl_cpu_times_lock;
struct wl_standin __wl_standins[WL_STANDINS];

/* The credential registry: one slot per pid (modulo), checked against the pid and its start time.  */
#define WL_REG_SLOTS 65536
struct wl_reg_entry
{
  int pid;
  unsigned int start;
  unsigned int uid;
  unsigned int gid;
};
static struct wl_reg_entry *wl_reg;
static int wl_reg_published;

static struct wl_reg_entry *
wl_reg_map (void)
{
  if (wl_reg == NULL)
    {
      static const char dir[] = WINLINUX_ROOT "/run/winlinux";
      static const char path[] = WINLINUX_ROOT "/run/winlinux/cred";
      long size = WL_REG_SLOTS * sizeof (struct wl_reg_entry);
      long m = -1;
      WL_RAW (__NR_mkdirat, WL_AT_FDCWD, (long) dir, 0755, 0, 0, 0);
      long fd = WL_RAW (__NR_openat, WL_AT_FDCWD, (long) path, 02 /* O_RDWR */ | 0100 /* O_CREAT */ | WL_O_CLOEXEC,
			0666, 0, 0);
      if (fd >= 0)
	{
	  long st[16];
	  if (WL_RAW (__NR_fstat, fd, (long) st, 0, 0, 0, 0) == 0 && st[6] < size)
	    WL_RAW (__NR_ftruncate, fd, size, 0, 0, 0, 0);
	  m = WL_RAW (__NR_mmap, 0, size, 3 /* PROT_READ|PROT_WRITE */, 1 /* MAP_SHARED */, fd, 0);
	  if ((unsigned long) m > -4096UL)
	    m = -1;
	  WL_RAW (__NR_close, fd, 0, 0, 0, 0, 0);
	}
      wl_reg = (struct wl_reg_entry *) m;
    }
  return wl_reg == (struct wl_reg_entry *) -1 ? NULL : wl_reg;
}

/* starttime of /proc/PID/stat, which tells a reused pid apart */
static unsigned int
wl_start_time (int pid)
{
  char path[32], buf[512];
  char *d = __wl_put_num (__wl_put_str (path, "/proc/"), pid);
  *__wl_put_str (d, "/stat") = '\0';
  long fd = WL_RAW (__NR_openat, WL_AT_FDCWD, (long) path, WL_O_CLOEXEC, 0, 0, 0);
  if (fd < 0)
    return 0;
  long n = WL_RAW (__NR_read, fd, (long) buf, sizeof (buf) - 1, 0, 0, 0);
  WL_RAW (__NR_close, fd, 0, 0, 0, 0, 0);
  if (n <= 0)
    return 0;
  buf[n] = '\0';
  char *p = NULL;
  for (char *q = buf; *q != '\0'; q++)
    if (*q == ')')
      p = q;
  if (p == NULL)
    return 0;
  unsigned int v = 0;
  int field = 2;
  for (p++; *p != '\0' && field <= 22; p++)
    if (*p == ' ')
      field++;
    else if (field == 22)
      v = v * 10 + (*p - '0');
  return v;
}

static void
wl_reg_publish (void)
{
  struct wl_reg_entry *r = wl_reg_map ();
  if (r == NULL)
    return;
  int pid = WL_RAW (__NR_getpid, 0, 0, 0, 0, 0, 0);
  struct wl_reg_entry *e = &r[pid % WL_REG_SLOTS];
  __atomic_store_n (&e->pid, 0, __ATOMIC_RELEASE);
  e->start = wl_start_time (pid);
  e->uid = __wl_cred.uid[1];
  e->gid = __wl_cred.gid[1];
  __atomic_store_n (&e->pid, pid, __ATOMIC_RELEASE);
  wl_reg_published = 1;
}

/* After a credential change: publish once the effective ids are not root's, and from then on keep them current.  */
void
__wl_reg_note (void)
{
  if (wl_reg_published || __wl_cred.uid[1] != 0 || __wl_cred.gid[1] != 0)
    wl_reg_publish ();
}

void
__wl_reg_fork_child (void)
{
  if (wl_reg_published)
    wl_reg_publish ();
}

void
__wl_reg_lookup (int pid, unsigned int *uid, unsigned int *gid)
{
  *uid = *gid = 0;
  struct wl_reg_entry *r = wl_reg_map ();
  if (r == NULL || pid <= 0)
    return;
  struct wl_reg_entry e = r[pid % WL_REG_SLOTS];
  if (e.pid == pid && e.start == wl_start_time (pid))
    {
      *uid = e.uid;
      *gid = e.gid;
    }
}

static unsigned int
wl_num (const char **s)
{
  unsigned int v = 0;
  while (**s >= '0' && **s <= '9')
    v = v * 10 + (*(*s)++ - '0');
  return v;
}

/* Takes the credentials execve passed as WINLINUX_CRED=r,e,s,rg,eg,sg,group:group... and removes the variable.  */
void
__wl_cred_init (char **envp)
{
  static const char var[] = WL_CRED_VAR;
  for (char **e = envp; e != NULL && *e != NULL; e++)
    {
      int i = 0;
      while (var[i] != '\0' && (*e)[i] == var[i])
	i++;
      if (var[i] != '\0')
	continue;
      const char *s = *e + i;
      struct wl_cred c = { .ngroups = 0 };
      for (int k = 0; k < 6; k++)
	{
	  unsigned int v = wl_num (&s);
	  if (k < 3)
	    c.uid[k] = v;
	  else
	    c.gid[k - 3] = v;
	  if (*s == ',')
	    s++;
	}
      while (*s >= '0' && *s <= '9' && c.ngroups < WL_NGROUPS)
	{
	  c.groups[c.ngroups++] = wl_num (&s);
	  if (*s == ':')
	    s++;
	}
      /* capabilities as exec gives them: all permitted for a root real or effective uid, effective for root euid */
      for (int w = 0; w < 2; w++)
	{
	  unsigned int full = w == 0 ? WL_CAP_FULL0 : WL_CAP_FULL1;
	  c.cap[1][w] = c.uid[0] == 0 || c.uid[1] == 0 ? full : 0;
	  c.cap[0][w] = c.uid[1] == 0 ? full : 0;
	}
      __wl_cred = c;
      __wl_reg_note ();
      for (; *e != NULL; e++)
	*e = e[1];
      break;
    }
}
#endif
