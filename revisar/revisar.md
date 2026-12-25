# Revisión · corrida 1 · 087a458b1892ec7d20bdf3a100c8d9046b1dc81d
779:error: failed to run custom build command for `sunrise-mod-host v0.1.0 (/home/runner/work/Absolute-LR-A/Absolute-LR-A/crates/sunrise-mod-host)`
780-
781-Caused by:
782-  process didn't exit successfully: `/home/runner/work/Absolute-LR-A/Absolute-LR-A/target/quick/build/sunrise-mod-host-ca5cbdd6437dcc81/build-script-build` (exit status: 101)
783-  --- stdout
784-  cargo:rerun-if-changed=/home/runner/work/Absolute-LR-A/Absolute-LR-A/crates/sunrise-mod-host/assets/lang
785-  cargo:rerun-if-env-changed=SUNRISE_GAME_BUILD_ID
786-
787-  --- stderr
788-
789-  thread 'main' (8551) panicked at crates/sunrise-mod-host/build.rs:8:5:
790-  game build identity must not be empty
791-  note: run with `RUST_BACKTRACE=1` environment variable to display a backtrace
792-warning: build failed, waiting for other jobs to finish...
793-note: If the build failed due to a missing target, you can run this command:
794-note: 
795-note:     rustup target install aarch64-linux-android
    main()
    ~~~~^^
  File "/home/runner/work/Absolute-LR-A/Absolute-LR-A/packaging/android/build_apk.py", line 559, in main
    build_library(args.profile, ndk, sdk, args.abi, check=True)
    ~~~~~~~~~~~~~^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^
  File "/home/runner/work/Absolute-LR-A/Absolute-LR-A/packaging/android/build_apk.py", line 216, in build_library
    run(*command, cwd=ROOT, env=env)
    ~~~^^^^^^^^^^^^^^^^^^^^^^^^^^^^^
  File "/home/runner/work/Absolute-LR-A/Absolute-LR-A/packaging/android/build_apk.py", line 113, in run
    subprocess.run([str(a) for a in args], check=True, **kwargs)
    ~~~~~~~~~~~~~~^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^
  File "/usr/lib/python3.14/subprocess.py", line 578, in run
    raise CalledProcessError(retcode, process.args,
                             output=stdout, stderr=stderr)
subprocess.CalledProcessError: Command '['cargo', 'ndk', '-t', 'arm64-v8a', '--platform', '26', 'check', '-Zbuild-std=std,panic_unwind', '--profile', 'quick', '-p', 'sunrise-android']' returned non-zero exit status 101.
