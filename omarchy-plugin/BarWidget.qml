import QtQuick
import Quickshell
import Quickshell.Io
import qs.Commons
import qs.Ui

// Lock icon: highlighted while a lockdown or lockout is running. Deliberately no countdown.
BarWidget {
  id: root
  moduleName: "georgeamccarthy.lockdown"
  property bool locked: false

  implicitWidth: button.implicitWidth
  implicitHeight: button.implicitHeight

  property bool lockedOut: false

  FileView {
    id: state
    path: Quickshell.env("HOME") + "/.local/state/lockdown/state.json"
    printErrors: false
    onLoaded: {
      try { root.locked = (JSON.parse(text()).end || 0) * 1000 > Date.now() } catch (e) { root.locked = false }
    }
  }
  FileView {
    id: lockout
    path: Quickshell.env("HOME") + "/.local/state/lockdown/lockout.json"
    printErrors: false
    onLoaded: {
      try { root.lockedOut = (JSON.parse(text()).end || 0) * 1000 > Date.now() } catch (e) { root.lockedOut = false }
    }
  }
  Timer { interval: 2000; running: true; repeat: true; triggeredOnStart: true; onTriggered: { state.reload(); lockout.reload() } }

  BarIconButton {
    id: button
    anchors.fill: parent
    bar: root.bar
    text: String.fromCodePoint(root.locked ? 0xF033E : root.lockedOut ? 0xF00AD : 0xF0FC6)  // lock / block-helper / lock-open-variant-outline
    slotSize: Style.bar.statusSlot
    active: root.locked || root.lockedOut
    useActiveColor: true
    tooltipText: root.locked ? "Locked down" : root.lockedOut ? "Locked out" : "Lockdown"
    onPressed: function(b) { if (root.bar && !root.locked) root.bar.run("lockdown") }
  }
}
