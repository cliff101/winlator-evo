# Adds socket passing to docker-systemctl-replacement. Usage: patch_systemctl.py <systemctl3.py> <output>
import sys

src, out = sys.argv[1], sys.argv[2]
s = open(src, encoding='utf-8').read()

method = '''    def pass_socket_fds(self, conf: SystemctlConf) -> Dict[str, str]:
        """ socket activation: the sockets of the service, from fd 3 on, as systemd passes them """
        if not conf.name().endswith(".service"):
            return {}
        names: List[str] = []
        for item in conf.getlist(Service, "Sockets", []):
            names += item.split()
        if not names:
            same = path_replace_extension(conf.name(), ".service", ".socket")
            wanted: List[str] = []
            for key in ("Requires", "Wants", "BindsTo"):
                for item in conf.getlist(Unit, key, []):
                    wanted += item.split()
            if self.unitfiles.load_conf(same) is not None and (same in wanted or self.is_enabled(same)):
                names = [same]
        activating = getattr(self, "_activating_socket", None)
        if activating and activating not in names:
            names.append(activating)
        socks: List[Tuple[str, int]] = []
        for name in names:
            sconf = self.unitfiles.load_conf(name)
            if sconf is None:
                continue
            sock = self.create_socket(sconf)
            if sock is None:
                continue
            if sock.type == socket.SOCK_STREAM:
                sock.listen(int(sconf.get(Socket, "Backlog", "128")))
            socks.append((name, fcntl.fcntl(sock.detach(), fcntl.F_DUPFD, 100)))
        for i, (name, fd) in enumerate(socks):
            os.dup2(fd, 3 + i)
            os.set_inheritable(3 + i, True)
            os.close(fd)
        if not socks:
            return {}
        return {"LISTEN_FDS": str(len(socks)), "LISTEN_PID": str(os.getpid()),
                "LISTEN_FDNAMES": ":".join(name for name, _ in socks)}
'''

anchor = "    def execve_from(self, conf: SystemctlConf, cmd: List[str], env: Dict[str, str]) -> NoReturn:\n"
assert s.count(anchor) == 1
s = s.replace(anchor, method + anchor)

line = "        env.update(envs) # set $HOME to ~$USER\n"
assert s.count(line) == 1
s = s.replace(line, line + "        env.update(self.pass_socket_fds(conf))\n")

# a socket unit starts its service at once, which gets the socket from pass_socket_fds
old = "        if not accept:\n            sock = self.create_socket(conf)\n"
assert s.count(old) == 1
s = s.replace(old, "        if not accept and not PASS_SOCKETS:\n            sock = self.create_socket(conf)\n")
old = ("        if not listening:\n            # we do not listen but have the service started right away\n"
       "            done = self.do_start_service_from(service_conf)\n")
assert s.count(old) == 1
s = s.replace(old, "        if not listening:\n            # we do not listen but have the service started right away\n"
                   "            self._activating_socket = conf.name()\n"
                   "            try:\n"
                   "                done = self.do_start_service_from(service_conf)\n"
                   "            finally:\n"
                   "                self._activating_socket = None\n")
old = "EXEC_SPAWN = False\n"
assert s.count(old) == 1
s = s.replace(old, old + "PASS_SOCKETS = True\n")

# sockets.target is part of booting, so the sockets installed for it start too
old = '"basic.target": "sockets.target"}\n'
assert s.count(old) == 1
s = s.replace(old, '"basic.target": "sockets.target", "sockets.target": "sysinit.target"}\n')

# Accept=yes sockets (polkit's agent helper): a listener process starts one service instance per connection
method = '''    def start_accepting_socket(self, conf: SystemctlConf, service_conf: SystemctlConf) -> bool:
        """ Accept=yes: one instance of the service per connection, with the connection as standard input (and output) """
        sock = self.create_socket(conf)
        if not sock:
            return False
        sock.listen(DefaultListenBacklog)
        listener = os.fork()
        if not listener:
            signal.signal(signal.SIGCHLD, signal.SIG_IGN)
            env = self.unitfiles.get_env(service_conf)
            cmds = service_conf.getlist(Service, "ExecStart", [])
            while cmds:
                conn, _ = sock.accept()
                if not os.fork():
                    sock.close()
                    os.dup2(conn.fileno(), 0)
                    socket_out = service_conf.get(Service, "StandardOutput", "") == "socket"
                    if socket_out:
                        os.dup2(conn.fileno(), 1)
                    conn.close()
                    self._socket_stdio = (True, socket_out)
                    exe, newcmd = self.unitfiles.expand_cmd(cmds[0], env, service_conf)
                    self.execve_from(service_conf, newcmd, env)
                conn.close()
            os._exit(1)
        sock.close()
        self.write_status_from(conf, MainPID=listener, AS="active")
        return True
'''
anchor = "    def do_start_socket_from(self, conf: SystemctlConf) -> bool:\n"
assert s.count(anchor) == 1
s = s.replace(anchor, method + anchor)
# ... whose standard input (and output) stay the connection instead of the journal
old = ("        if EXEC_DUP2:\n            os.dup2(std.inp.fileno(), sys.stdin.fileno())\n"
       "            os.dup2(std.out.fileno(), sys.stdout.fileno())\n")
assert s.count(old) == 1
s = s.replace(old, "        socket_stdio = getattr(self, \"_socket_stdio\", None)\n        if EXEC_DUP2:\n"
                   "            if not socket_stdio:\n                os.dup2(std.inp.fileno(), sys.stdin.fileno())\n"
                   "            if not socket_stdio or not socket_stdio[1]:\n                os.dup2(std.out.fileno(), sys.stdout.fileno())\n")
old = "        listening=False\n        if not accept and not PASS_SOCKETS:\n"
assert s.count(old) == 1
s = s.replace(old, "        listening=False\n        if accept:\n            listening = True\n"
                   "            service_result = self.start_accepting_socket(conf, service_conf) and \"success\" or \"failed\"\n"
                   "        if not accept and not PASS_SOCKETS:\n")
old = '''        if not accept:
            # we do not listen but have the service started right away
            done = self.do_stop_service_from(service_conf)
            service_result = done and "success" or "failed"
        else:
            done = self.do_stop_service_from(service_conf)
            service_result = done and "success" or "failed"
'''
assert s.count(old) == 1
s = s.replace(old, '''        if not accept:
            # we do not listen but have the service started right away
            done = self.do_stop_service_from(service_conf)
            service_result = done and "success" or "failed"
        else:
            listener = to_intN(self.read_status_from(conf).get("MainPID"))
            if listener:
                os.kill(listener, signal.SIGTERM)
            self.write_status_from(conf, MainPID=None, AS="inactive")
            service_result = "success"
''')

# the system bus is wanted here (systemd's own daemons stay ignored)
old = "      network*\n      dbus*\n      systemd-*\n"
assert s.count(old) == 1
s = s.replace(old, "      network*\n      systemd-*\n")

# --global, which packages use for their user units: user mode with the configuration in /etc, as systemd keeps it
old = '''    # _o.add_option("--global", action="store_true", dest="globally", default=_globally,
    #    help="Enable/disable unit files globally") # for all user logins
'''
assert s.count(old) == 1
s = s.replace(old, '''    _o.add_option("--global", action="store_true", dest="globally", default=False,
                  help="Enable/disable unit files globally") # for all user logins
''')
old = "    _user_mode = opt.user\n"
assert s.count(old) == 1
s = s.replace(old, old + "    if opt.globally:\n        _user_mode = True\n        os.environ[\"XDG_CONFIG_HOME\"] = \"/etc\"\n")

open(out, 'w', encoding='utf-8', newline='\n').write(s)
print('patched', out)
