import QtQuick
import Quickshell
import Quickshell.Io
import qs.Commons
import qs.Ui

// Lock icon: highlighted while a lockdown is running. Deliberately no countdown.
BarWidget {
  id: root
  moduleName: "georgeamccarthy.lockdown"
  property bool locked: false

  implicitWidth: button.implicitWidth
  implicitHeight: button.implicitHeight

  FileView {
    id: state
    path: Quickshell.env("HOME") + "/.local/state/lockdown/state.json"
    printErrors: false
    onLoaded: {
      try { root.locked = (JSON.parse(text()).end || 0) * 1000 > Date.now() } catch (e) { root.locked = false }
    }
  }
  Timer { interval: 2000; running: true; repeat: true; triggeredOnStart: true; onTriggered: state.reload() }

  BarIconButton {
    id: button
    anchors.fill: parent
    bar: root.bar
    text: String.fromCodePoint(root.locked ? 0xF033E : 0xF0FC6)  // lock / lock-open-variant-outline
    slotSize: Style.bar.statusSlot
    active: root.locked
    useActiveColor: true
    tooltipText: root.locked ? "Locked down" : "Lockdown"
    onPressed: function(b) { if (root.bar && !root.locked) root.bar.run("lockdown") }
  }
}
