#!/bin/sh
DE="$1"; SIZE="$2"
export DISPLAY=:1 HOME=/root
mkdir -p /root/.lb-queue /root/imports /tmp/.X11-unix
need() { ! command -v "$1" >/dev/null 2>&1; }
missing() {
    need Xvnc || need websockify || need openbox || need xterm || need vncpasswd || [ ! -d /usr/share/novnc ] ||
    { [ "$DE" = xfce ] && need startxfce4; }
}
if missing; then
    echo "installing desktop..."
    if command -v apt-get >/dev/null; then
        export DEBIAN_FRONTEND=noninteractive
        PKGS="tigervnc-standalone-server tigervnc-tools novnc websockify openbox xterm fonts-dejavu fonts-noto-core"
        [ "$DE" = xfce ] && PKGS="$PKGS xfce4 dbus-x11"
        dpkg --configure -a; apt-get update && apt-get install -y $PKGS || exit 1
    else
        PKGS="tigervnc novnc websockify openbox xterm font-dejavu font-noto-arabic adwaita-icon-theme"
        [ "$DE" = xfce ] && PKGS="$PKGS xfce4 dbus-x11"
        apk update && apk add $PKGS || exit 1
    fi
fi
umask 077
vncpasswd -f < /root/.lb-pass > /root/.lb-vncpasswd || exit 1
umask 022
rm -f /tmp/.X1-lock /tmp/.X11-unix/X1
Xvnc :1 -geometry "$SIZE" -depth 24 -localhost -rfbport 5901 -SecurityTypes VncAuth -PasswordFile /root/.lb-vncpasswd &
X=$!
sleep 3
if [ "$DE" = xfce ]; then
    dbus-launch --exit-with-session startxfce4 &
else
    openbox &
    xterm -geometry 90x28+10+10 &
fi
websockify --web /usr/share/novnc 127.0.0.1:6080 127.0.0.1:5901 &
while kill -0 $X 2>/dev/null; do
    for j in /root/.lb-queue/*.job; do
        [ -f "$j" ] || continue
        mv "$j" "$j.run"
        ( sh "$j.run"; rm -f "$j.run" ) &
    done
    sleep 1
done
