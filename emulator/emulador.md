# Emulador · corrida 3 · e1fa7759b8fa670dcad0eb9541761b97d3673f09
compilación: success / juego: failure

yes: standard output: Broken pipe

* daemon not running; starting now at tcp:5037
* daemon started successfully
iniciado en 104 s
Performing Streamed Install
Success
Android 14 | GLES 196608 | vulkan ranchu | Physical size: 1280x720
Traceback (most recent call last):
  File "/home/runner/work/Absolute-LR-A/Absolute-LR-A/tools/emulator/play.py", line 87, in <module>
    sh("am start -W -n " + PKG + "/.ui.MainActivity"); time.sleep(6); shot("interfaz")
                                                                      ~~~~^^^^^^^^^^^^
  File "/home/runner/work/Absolute-LR-A/Absolute-LR-A/tools/emulator/play.py", line 39, in shot
    subprocess.run(["convert", f"{OUT}/{name}.png", "-resize", "960x", "-quality", "80", f"{OUT}/{name}.jpg"], check=False)
    ~~~~~~~~~~~~~~^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^
  File "/usr/lib/python3.14/subprocess.py", line 555, in run
    with Popen(*popenargs, **kwargs) as process:
         ~~~~~^^^^^^^^^^^^^^^^^^^^^^
  File "/usr/lib/python3.14/subprocess.py", line 1039, in __init__
    self._execute_child(args, executable, preexec_fn, close_fds,
    ~~~~~~~~~~~~~~~~~~~^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^
                        pass_fds, cwd, env,
                        ^^^^^^^^^^^^^^^^^^^
    ...<5 lines>...
                        gid, gids, uid, umask,
                        ^^^^^^^^^^^^^^^^^^^^^^
                        start_new_session, process_group)
                        ^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^
  File "/usr/lib/python3.14/subprocess.py", line 1990, in _execute_child
    raise child_exception_type(errno_num, err_msg, err_filename)
FileNotFoundError: [Errno 2] No such file or directory: 'convert'

