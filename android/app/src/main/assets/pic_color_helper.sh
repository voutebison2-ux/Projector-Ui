#!/system/bin/sh
# Applies PIC's color calibration to every app through SurfaceFlinger. Must run as root.
# Usage: sh pic_color_helper.sh <launcher files dir>
# A newer copy takes over from an older one; the helper stops if the launcher is uninstalled.
DIR="$1"
[ -d "$DIR" ] || exit 2
[ "$(id -u)" = "0" ] || exit 3

echo "$$" > "$DIR/color_owner"
chmod 644 "$DIR/color_owner"
last=""
reported=""
state="wait"
beat=0

reset_color() {
    service call SurfaceFlinger 1015 i32 0 >/dev/null 2>&1
}

while :; do
    if [ ! -d "$DIR" ]; then
        reset_color
        exit 0
    fi
    owner=""
    read -r owner < "$DIR/color_owner"
    [ "$owner" = "$$" ] || exit 0

    line=""
    [ -f "$DIR/color_matrix" ] && read -r line < "$DIR/color_matrix"
    if [ -n "$line" ] && [ "$line" != "$last" ]; then
        last="$line"
        case "$line" in
            *[!0-9.\ -]*) state="invalid" ;;
            *)
                set -- $line
                if [ $# -eq 16 ]; then
                    out=$(service call SurfaceFlinger 1015 i32 1 \
                        f "$1" f "$2" f "$3" f "$4" f "$5" f "$6" f "$7" f "$8" \
                        f "$9" f "${10}" f "${11}" f "${12}" f "${13}" f "${14}" f "${15}" f "${16}" 2>&1)
                    case "$out" in
                        *Error*|*rror:*|*ermitted*|*enied*|*"not exist"*) state="failed" ;;
                        *) state="ok" ;;
                    esac
                else
                    state="invalid"
                fi
                ;;
        esac
    fi
    # Report at once after a change, otherwise only every 10 s to spare the flash storage.
    if [ "$line" != "$reported" ] || [ "$beat" -le 0 ]; then
        echo "$state" > "$DIR/color_status"
        chmod 644 "$DIR/color_status"
        reported="$line"
        beat=10
    fi
    beat=$((beat - 1))
    sleep 1
done
