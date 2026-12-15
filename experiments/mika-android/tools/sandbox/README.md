# 沙箱原生程序:来源、许可证与源码发布

CardDock 修订了本说明，以下相对路径以仓库内的 `experiments/mika-android/` 或解压后的源码包为起点。

Mika 的沙箱带三个可执行文件,都在 `embedded/src/main/jniLibs/arm64-v8a/`,随 APK 安装到 `nativeLibraryDir`。
Mika 只以子进程方式运行它们,不链接它们。

| 文件 | 是什么 | 来源 | 版本 | 许可证 |
|---|---|---|---|---|
| `libproot.so` | PRoot 本体,静态链接 talloc | PRoot:`sources.lock` 里的 `proot` 源码包,加 `patches/proot-*.patch`;talloc:`sources.lock` 里的 `talloc` 源码包,只编 `talloc.c`,未修改 | PRoot 5.4.0、talloc 2.4.3 | GPL-2.0-or-later(PRoot)、LGPL-3.0-or-later(talloc) |
| `libproot_loader.so` | PRoot 的载入器(静态、`-nostdlib`) | 同一个 PRoot 源码包 | 5.4.0 | GPL-2.0-or-later |
| `libmikarun.so` | Mika 的沙箱启动器(超时、断网、清场) | `app/src/main/cpp/mikarun/mikarun.c` | 随 Mika | Apache-2.0 |

许可证全文和版权声明(`licenses/THIRD_PARTY_NOTICES.md`)都在仓库根目录的 `licenses/`。

## 自带的运行环境

运行环境(Alpine 3.22 最小根文件系统 + Python、Node 等软件包)随 APK 发布,在
`embedded/src/main/assets/runtime/rootfs.tar.xz`。手机首次启动 Mika 时在后台解到 `files/sandbox/rootfs`,不联网。

- `runtime/sources.lock`:最小根文件系统的地址与 SHA-256,以及每个软件包的仓库、版本、APKINDEX 校验值、`.apk` 的 SHA-256。
- `build-runtime.py`:按 `sources.lock` 下载、校验后拼成 `rootfs.tar.xz`。全程不运行 apk:按 apk 的布局解开软件包,
  并用软件包签过名的元数据写出 `/lib/apk/db/installed`,所以运行环境里的 apk 看到的数据库是一致的。
  每个 `.apk` 都要核对:锁文件里的 SHA-256、它自己的 RSA 签名(公钥取自钉住的最小根文件系统)、控制段校验值与 APKINDEX 一致、
  数据段与签过名的 `.PKGINFO` 里的 `datahash` 一致。会在手机上执行的安装脚本与触发器必须逐个列进 `SCRIPTS_NOT_RUN`
  (按内容的 SHA-256 钉住,并写明为什么不跑也正确),否则构建失败。
  同时生成 `app/src/main/java/com/wangzan101/mika/cap/sandbox/BundledRuntime.kt`(版本、SHA-256、大小)与
  `app/src/main/assets/runtime/packages.json`(所有软件包、版本、许可证;「开源许可」页从它生成)。
- 产物逐字节可重现:

```bash
python3 tools/sandbox/build-runtime.py --resolve   # 换 Alpine 小版本或软件包后重新求依赖,改写 runtime/sources.lock
python3 tools/sandbox/build-runtime.py             # 生成 rootfs.tar.xz、BundledRuntime.kt、packages.json
python3 tools/sandbox/build-runtime.py --check     # 重新生成并与仓库里的产物比较,不一致退出 1
```

`build-runtime.py` 里的 `WANT` 必须与 core 的 `SANDBOX_PACKAGES` 一致(`BundledRuntimeTest` 核对)。

运行环境包含 `tzdata`。每次启动命令时,`ProcRunner.env` 都把手机当前的 IANA 时区写入 `TZ`,
让命令行、Python 和 Node 的本地时间与手机一致,并保留夏令时和历史偏移规则;手机切换时区后,下一条命令随之更新。

## 文件

- `sources.lock`:每行 `名称 版本 下载地址 SHA-256`。编译和打源码包都只用这里列出的源码包,下载后先核对 SHA-256。
- `patches/`:对上游源码的修改,文件名 `<名称>-<序号>-<说明>.patch`,按文件名顺序以 `patch -p1` 打上。补丁跟随被修改组件的许可证。
  - `proot-0001-exitkill.patch`:给 PRoot 的跟踪选项加上 `PTRACE_O_EXITKILL`。这样 PRoot 退出时(即使被 SIGKILL 杀掉),内核会杀掉所有被跟踪的进程,沙箱里的命令不会在后台继续运行。
  - `proot-0002-seccomp-trap-enosys.patch`:安卓给 App 装的 seccomp 策略对新系统调用(io_uring、clone3、faccessat2、epoll_pwait2、rseq 等)发 SIGSYS,且比后装的任何过滤器优先,沙箱里的程序一试探就被杀。PRoot 在这种 SIGSYS(`si_code == SYS_SECCOMP`)的信号停止处把返回值改成 `-ENOSYS` 并取消信号,程序走自己的退路;arm64 上只带 `AT_EACCESS` 的 faccessat2 改发成 faccessat(App 进程实际与有效身份总相同,两者等价),权限判断仍由内核给出。
  - `proot-0003-arm64-new-path-syscalls.patch`:PRoot 5.4.0 的 arm64 调用号表只到 statx(291),之后新增的调用 PRoot 认不出,平台放行时它们带着没转换的路径直达内核,按宿主路径执行(例如 musl 的 `faccessat(…, AT_EACCESS)` 先试 faccessat2,判断的是错误的文件)。补上这些编号并加进 PRoot 的 seccomp 跟踪列表:faccessat2、fchmodat2 与 faccessat、fchmodat 一样转换路径;execveat(会绕过 execve 的处理)、openat2(`RESOLVE_*` 规则针对沙箱内的目录树)、io_uring_setup(路径操作不经系统调用)、新挂载接口(open_tree、move_mount、fspick、mount_setattr、open_tree_attr)与 setxattrat 等 *xattrat、file_getattr/file_setattr 一律返回 `-ENOSYS`,调用方退回老的调用,由 PRoot 正常转换。同时修正查表时的越界判断(`index > length` 改为 `>=`)。
  - `proot-0004-link2symlink-fstat-nonfile.patch`:link2symlink 扩展在 fstat 返回时把描述符的 `/proc` 链接当路径 lstat;管道、套接字等(`pipe:[…]`)lstat 失败后,原代码接着读未初始化的 stat 结构,随栈上残留值不同,时而把成功的 fstat 改成 -1(EPERM)。启动时检查标准描述符的程序(node 会直接 abort)因此随机失败。改为 lstat 失败即不处理;`" (deleted)"` 后缀只在读到链接后检查;链接目标消失时返回 -errno 而不是 -1。
- `build-native.sh`:从 `sources.lock` 下载源码、核对 SHA-256、打补丁,用 NDK 28.2.13676358(API 30)交叉编译三个程序。

## 使用发布页的源码包

解压后在 `mika-0.1.38-gpl-sources/` 内运行以下命令。原生程序源码包已放在编译脚本读取的 `build/sandbox-native/dl/`，补丁在 `tools/sandbox/patches/`。Alpine 组件的构建配方、上游源码和 SHA-512 清单在 `runtime/`。

```bash
export ANDROID_NDK_HOME=$ANDROID_HOME/ndk/28.2.13676358
tools/sandbox/build-native.sh
python3 tools/sandbox/build-runtime.py
shasum -a 256 -c SHA256SUMS.runtime
```

生成根文件系统需要从 Alpine 获取锁文件指定的二进制软件包。镜像可能移除旧版本，例如 `python3-3.12.15-r0.apk`。如有原始缓存，可放入 `build/sandbox-runtime/dl/`，脚本会核对哈希与签名。不要用其他版本替代。要直接核对已发布产物，可以在卡坞对应标签的 `experiments/mika-android/` 下用源码包中的 `SHA256SUMS.runtime` 校验仓库文件。

## 重现编译

```bash
export ANDROID_NDK_HOME=$ANDROID_HOME/ndk/28.2.13676358
tools/sandbox/build-native.sh           # 编译并覆盖 embedded/src/main/jniLibs/arm64-v8a/ 里的产物
tools/sandbox/build-native.sh --check   # 只重编并与仓库里的产物比较 SHA-256,不一致退出 1
```

编译时会做路径前缀映射,并且不写 build-id,所以同一个 NDK 编出的产物逐字节相同。用 `--check` 可以确认仓库里的二进制确实来自这些源码。

## 发布 APK 时一起发布源码包

在 `experiments/mika-android/` 中运行。保留脚本使用的相对路径，收录两份原生源码、四个补丁、启动器、运行时客户端、许可证和 Alpine 各组件的对应源码。

```bash
set -e
VERSION=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)
NAME=mika-$VERSION-gpl-sources
mkdir -p build/gpl-sources
STAGE=$(mktemp -d build/gpl-sources/stage.XXXXXXXX)
OUT="$STAGE/$NAME"
mkdir -p "$OUT/build/sandbox-native/dl"
while read -r name version url sum; do
  case "$name" in ''|'#'*) continue ;; esac
  file="$OUT/build/sandbox-native/dl/$name-$version.tar.gz"
  curl -fsSL --proto '=https' --proto-redir '=https' "$url" -o "$file"
  echo "$sum  $file" | shasum -a 256 -c -
done < tools/sandbox/sources.lock
git ls-files -z LICENSE licenses tools/sandbox app/src/main/cpp/mikarun/mikarun.c \
  app/src/main/assets/sandbox/mika app/src/main/assets/runtime/packages.json \
  app/src/main/java/com/wangzan101/mika/cap/sandbox/BundledRuntime.kt | \
  COPYFILE_DISABLE=1 tar -cf - --null -T - | tar -xf - -C "$OUT"
cp tools/sandbox/README.md "$OUT/README.md"
shasum -a 256 embedded/src/main/jniLibs/arm64-v8a/lib{proot,proot_loader,mikarun}.so \
  embedded/src/main/assets/runtime/rootfs.tar.xz > "$OUT/SHA256SUMS.runtime"
python3 tools/sandbox/runtime-sources.py "$OUT/runtime"
COPYFILE_DISABLE=1 tar -czf "build/gpl-sources/$NAME.tar.gz" -C "$STAGE" "$NAME"
```

上传前核对 `runtime/SOURCES.txt` 列出的文件和 SHA-512，以及 `sources.lock` 里的原生源码 SHA-256。同一份运行环境可复用已验证的上游源码，构建文件须取自本次发布的代码。源码包与 APK 在同一发布页提供。
