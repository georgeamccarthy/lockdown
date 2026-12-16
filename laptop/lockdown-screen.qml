// Full-screen lock overlay for a lockdown started on the phone: covers every monitor above all windows
// and the bar, and takes the keyboard, so nothing underneath can be used. Quits by itself at the end time.
// Run by the lockdown daemon: LOCKDOWN_END=<unix seconds> qs -p lockdown-screen.qml
import QtQuick
import Quickshell
import Quickshell.Wayland

ShellRoot {
  id: root
  property real end: Number(Quickshell.env("LOCKDOWN_END") || 0) * 1000
  property real now: Date.now()

  function two(n) { return (n < 10 ? "0" : "") + n }
  function left() {
    const s = Math.max(0, Math.ceil((end - now) / 1000))
    const h = Math.floor(s / 3600), m = Math.floor(s % 3600 / 60)
    return (h ? h + ":" + two(m) : m) + ":" + two(s % 60)
  }

  Timer {
    interval: 250; running: true; repeat: true; triggeredOnStart: true
    onTriggered: { root.now = Date.now(); if (root.now >= root.end) Qt.quit() }
  }

  Variants {
    model: Quickshell.screens
    PanelWindow {
      required property var modelData
      screen: modelData
      anchors { top: true; bottom: true; left: true; right: true }
      exclusionMode: ExclusionMode.Ignore
      WlrLayershell.layer: WlrLayer.Overlay
      WlrLayershell.keyboardFocus: WlrKeyboardFocus.Exclusive
      WlrLayershell.namespace: "lockdown-screen"
      color: "#1a1b26"

      MouseArea { anchors.fill: parent; hoverEnabled: true; acceptedButtons: Qt.AllButtons }  // swallow clicks
      Item { anchors.fill: parent; focus: true; Keys.onPressed: e => e.accepted = true }        // and keys

      Column {
        anchors.centerIn: parent
        spacing: 10
        Text {
          anchors.horizontalCenter: parent.horizontalCenter
          text: String.fromCodePoint(0xF033E); color: "#7aa2f7"
          font { family: "JetBrainsMono Nerd Font"; pixelSize: 72 }
        }
        Text {
          anchors.horizontalCenter: parent.horizontalCenter
          text: "Locked down"; color: "#c0caf5"
          font { family: "JetBrainsMono Nerd Font"; pixelSize: 34; bold: true }
        }
        Text {
          anchors.horizontalCenter: parent.horizontalCenter
          text: "until " + Qt.formatTime(new Date(root.end), "HH:mm"); color: "#565f89"
          font { family: "JetBrainsMono Nerd Font"; pixelSize: 20 }
        }
        Text {
          anchors.horizontalCenter: parent.horizontalCenter
          topPadding: 20
          text: root.left(); color: "#c0caf5"
          font { family: "JetBrainsMono Nerd Font"; pixelSize: 80 }
        }
      }
    }
  }
}
