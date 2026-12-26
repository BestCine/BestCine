#!/usr/bin/env bash

set -euo pipefail

usage() {
    echo "Usage: $0 <app-root> <output-appimage> <appimagetool-path> [--update-information <value>] [--website-url <value>]" >&2
}

if [[ $# -lt 3 ]]; then
    usage
    exit 2
fi

app_root="$1"
output_appimage="$2"
appimagetool_path="$3"
shift 3

update_information="${APPIMAGE_UPDATE_INFORMATION:-${UPDATE_INFORMATION:-}}"
website_url="${APPIMAGE_WEBSITE_URL:-}"

while [[ $# -gt 0 ]]; do
    case "$1" in
        --update-information)
            [[ $# -ge 2 ]] || {
                echo "Missing value for --update-information" >&2
                exit 2
            }
            update_information="$2"
            shift 2
            ;;
        --website-url)
            [[ $# -ge 2 ]] || {
                echo "Missing value for --website-url" >&2
                exit 2
            }
            website_url="$2"
            shift 2
            ;;
        *)
            echo "Unknown argument: $1" >&2
            usage
            exit 2
            ;;
    esac
done

if [[ ! -d "$app_root" ]]; then
    echo "App root not found: $app_root" >&2
    exit 1
fi

if [[ ! -x "$appimagetool_path" ]]; then
    echo "appimagetool is not executable: $appimagetool_path" >&2
    exit 1
fi

script_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=linux-shortcut-definition.sh
source "$script_dir/linux-shortcut-definition.sh"

work_dir="$(mktemp -d "${TMPDIR:-/tmp}/nuvio-appimage.XXXXXX")"
cleanup() {
    rm -rf "$work_dir"
}
trap cleanup EXIT

app_dir="$work_dir/BestCine.AppDir"
mkdir -p "$app_dir"
cp -a "$app_root"/. "$app_dir/"

desktop_file="$app_dir/${NUVIO_LINUX_SHORTCUT_NAME}.desktop"
nuvio_linux_write_desktop_entry_file "$desktop_file" "AppRun %u" "$NUVIO_LINUX_SHORTCUT_NAME"
if [[ -n "$website_url" ]]; then
    printf 'X-AppImage-Website=%s\n' "$website_url" >> "$desktop_file"
fi
if [[ -n "$update_information" ]]; then
    printf 'X-AppImage-UpdateInformation=%s\n' "$update_information" >> "$desktop_file"
fi

icon_source="$app_dir/lib/BestCine.png"
if [[ ! -f "$icon_source" ]]; then
    icon_source="$app_dir/lib/Nuvio.png"
fi
if [[ ! -f "$icon_source" ]]; then
    echo "Expected AppImage icon at $icon_source" >&2
    exit 1
fi
cp "$icon_source" "$app_dir/${NUVIO_LINUX_SHORTCUT_NAME}.png"
ln -sf "${NUVIO_LINUX_SHORTCUT_NAME}.png" "$app_dir/.DirIcon"

# Bundle libmpv and non-core multimedia shared libraries into usr/lib so the
# AppImage works out of the box on distros without system mpv-libs (e.g. Fedora)
# while excluding core glibc/X11/Wayland/GPU/audio system libraries per AppImage
# best practices.
bundle_dir="$app_dir/usr/lib"
mkdir -p "$bundle_dir"

is_excluded_syslib() {
    local name="$1"
    case "$name" in
        linux-vdso.so*|ld-linux*.so*|libc.so*|libm.so*|libdl.so*|librt.so*|libpthread.so*|libresolv.so*|libnsl.so*|libutil.so*|libcrypt.so*|libanl.so*|libmvec.so*) return 0 ;;
        libgcc_s.so*|libstdc++.so*|libgomp.so*) return 0 ;;
        libGL.so*|libGLX*.so*|libGLdispatch.so*|libEGL.so*|libGLES*.so*|libOpenGL.so*|libdrm*.so*|libgbm.so*|libvulkan.so*|libcuda*.so*|libnvidia*.so*) return 0 ;;
        libX11*.so*|libXext.so*|libXrender.so*|libXrandr.so*|libXi.so*|libXfixes.so*|libXcursor.so*|libXdamage.so*|libXcomposite.so*|libXinerama.so*|libXtst.so*|libXxf86vm.so*|libXau.so*|libXdmcp.so*|libxcb*.so*|libxshmfence.so*|libICE.so*|libSM.so*|libXss.so*) return 0 ;;
        libwayland-*.so*|libxkbcommon*.so*) return 0 ;;
        # Keep core host audio stacks excluded, but allow optional libs linked by
        # Ubuntu's libmpv (libsndio, libjack) to be bundled as fallback for distros
        # like Fedora/Atomic that do not ship them by default.
        libasound.so*|libpulse*.so*|libpipewire-*.so*) return 0 ;;
        libgtk-*.so*|libgdk-*.so*|libgdk_pixbuf-*.so*|libglib-*.so*|libgobject-*.so*|libgio-*.so*|libgmodule-*.so*|libgthread-*.so*|libpango*.so*|libcairo*.so*|libatk*.so*|libharfbuzz*.so*|libfontconfig.so*|libfreetype.so*|libexpat.so*|libpixman-*.so*|libthai.so*|libfribidi.so*|libepoxy.so*) return 0 ;;
        libdbus-*.so*|libsystemd.so*|libudev.so*|libcap.so*|libselinux.so*|libpcre*.so*|libffi.so*|libz.so*|libbz2.so*|liblzma.so*|libzstd.so*|libuuid.so*|libmount.so*|libblkid.so*|libattr.so*|libacl.so*|libgpg-error.so*|libgcrypt.so*) return 0 ;;
        libssl.so*|libcrypto.so*|libgnutls.so*|libnss*.so*|libnspr*.so*|libp11-kit.so*|libtasn1.so*|libnettle.so*|libhogweed.so*|libgmp.so*|libcom_err.so*|libgssapi_krb5.so*|libkrb5*.so*|libk5crypto.so*|libkeyutils.so*) return 0 ;;
        libwebkit2gtk-*.so*|libjavascriptcoregtk-*.so*|libsoup-*.so*) return 0 ;;
        *) return 1 ;;
    esac
}

bundle_shared_lib_tree() {
    local target="$1"
    [[ -f "$target" ]] || return 0
    while IFS= read -r line; do
        local lib_path=""
        if [[ "$line" == *"=> /"* ]]; then
            lib_path="$(printf '%s\n' "$line" | awk '{for(i=1;i<=NF;i++) if($i=="=>") {print $(i+1); break}}')"
        elif [[ "$line" == /* ]]; then
            lib_path="$(printf '%s\n' "$line" | awk '{print $1}')"
        fi
        [[ -n "$lib_path" && -f "$lib_path" ]] || continue
        local soname
        soname="$(basename "$lib_path")"
        if is_excluded_syslib "$soname"; then
            continue
        fi
        if [[ ! -e "$bundle_dir/$soname" ]]; then
            cp -L "$lib_path" "$bundle_dir/$soname" 2>/dev/null || continue
        fi
    done < <(ldd "$target" 2>/dev/null || true)
}

libmpv_host="$(ldconfig -p 2>/dev/null | awk '/libmpv\.so\.2/{print $NF; exit}')"
if [[ -z "$libmpv_host" ]]; then
    libmpv_host="$(find /usr/lib /usr/lib64 /lib -maxdepth 3 -name 'libmpv.so.2' 2>/dev/null | head -n 1 || true)"
fi
if [[ -n "$libmpv_host" && -f "$libmpv_host" ]]; then
    cp -L "$libmpv_host" "$bundle_dir/libmpv.so.2"
    ln -sf "libmpv.so.2" "$bundle_dir/libmpv.so"
    bundle_shared_lib_tree "$libmpv_host"
    printf 'Bundled libmpv + %d fallback shared libs into AppDir/usr/lib\n' "$(find "$bundle_dir" -maxdepth 1 -type f | wc -l)"
else
    echo "Warning: libmpv.so.2 not found on build host; AppImage will rely on host libmpv." >&2
fi

cat > "$app_dir/AppRun" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
here="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
# Append bundled multimedia runtime libs as fallback (uses native distro libmpv
# when available, and falls back seamlessly to bundled libmpv on distros like Fedora).
if [[ -d "$here/usr/lib" ]]; then
    export LD_LIBRARY_PATH="${LD_LIBRARY_PATH:+${LD_LIBRARY_PATH}:}$here/usr/lib"
fi
executable_path="$here/bin/BestCine"
if [[ ! -x "$executable_path" ]]; then
    executable_path="$here/bin/bestcine"
fi
if [[ ! -x "$executable_path" ]]; then
    executable_path="$here/bin/Nuvio"
fi
exec "$executable_path" "$@"
EOF
chmod +x "$app_dir/AppRun"

mkdir -p "$(dirname "$output_appimage")"
appimagetool_args=("$app_dir" "$output_appimage")
if [[ -n "$update_information" ]]; then
    appimagetool_args=("-u" "$update_information" "${appimagetool_args[@]}")
fi

ARCH=x86_64 "$appimagetool_path" --appimage-extract-and-run "${appimagetool_args[@]}"

if [[ ! -f "$output_appimage" ]]; then
    echo "Expected AppImage output was not produced: $output_appimage" >&2
    exit 1
fi

chmod +x "$output_appimage"
printf 'Built AppImage artifact: %s\n' "$output_appimage"
