# Testing Shortest Clue

There are two ways to check the plugin:

1. **Automated tests** (`./gradlew test`): no game needed.
2. **The Shortest Clue Debug plugin**: a second plugin that starts next to Shortest Clue in a development
   client. It has a clue picker and a test tools panel that pretends items, STASH unit states and a whole hot/cold
   clue, so each feature can be tried in game without owning the real clue or items.

The debug plugin lives in `src/test` only. Nothing in `src/test` goes into the plugin jar, so it never reaches the
Plugin Hub, and Shortest Clue itself has no debug code or settings. The debug plugin reaches into Shortest Clue and
RuneLite's clue plugin by reflection instead (`Peek`).

None of this sends anything to the game server. It only changes what Shortest Clue and RuneLite's clue plugin
believe about your clue, items and STASH units.

## 1. Automated tests

```
./gradlew test
```

Most tests check one piece of logic against RuneLite's own clue data (key steps, kill places, items needed,
STASH units, settings). A few are worth knowing about:

- `HotColdSimulationTest` plays every master and every beginner hot/cold clue to the end, once with each spot
  as the answer, using the same planner the plugin uses. The readings come from the answer's distance and
  RuneLite's own hot/cold solver narrows the spots. It prints a summary line per clue type (spots, unsolved,
  readings, steps, teleports and rough ticks per clue). Run it with `./gradlew test --tests '*HotColdSimulation*' -i`
  to see the numbers; use it to compare a change to `HotColdPlanner` before and after.
- `PluginInjectionTest` checks the plugin injects no other plugin (since RuneLite 1.13.1 that stops it loading).
- `DebugPluginTest` checks Shortest Clue has no debug code or settings, and that every field and method the debug
  plugin reaches by name still exists. If you rename one of them, this test tells you to update the debug plugin.
- `TestToolsPanelTest` checks every test case in the test tools panel still finds its clue in the picker.

## 2. Running the plugins in a development client

`src/test/java/com/shortestclue/ShortestCluePluginTest.java` has a `main` method that starts RuneLite with
Shortest Clue and the Shortest Clue Debug plugin built in, as in RuneLite's example plugin template. In IntelliJ:

1. Open the project (it is a normal Gradle project).
2. Run `ShortestCluePluginTest.main` with the VM option `-ea` and the program argument `--developer-mode`.
3. In that client, install **Shortest Path** from the Plugin Hub if it isn't already: Shortest Clue only
   computes targets and asks Shortest Path to draw the path.

The debug plugin is on by default. Turn it off in the plugin list to play with Shortest Clue alone.

## 3. The clue picker

The "Shortest Clue debug" sidebar panel lists every clue RuneLite knows. Ticking one makes it the active clue: the
debug plugin gives it to RuneLite's clue plugin, as if you had read it, and Shortest Clue paths to it. Untick it to
go back to the clue you had before.

- Reading a real clue, or picking a new one up, replaces the picked clue, so a forgotten pick never hides your real
  one.
- Like reading a clue, picking one restarts the clue held before: a real hot/cold clue's readings are gone.
- The debug plugin also marks the active clue's places on the world map.

In the debug plugin's settings:

- **Show clue icons on world map** draws an icon on the world map at each clue in the picker's current filter.
  Clicking an icon makes that clue the active one.
- **Show test tools panel** adds the test tools panel below (on by default).

## 4. The test tools panel

A second, grey sidebar icon "Shortest Clue TEST TOOLS" appears next to the picker's.

| File (`src/test/java/com/shortestclue/`) | What it is |
|---|---|
| `debug/ShortestClueDebugPlugin.java` | The debug plugin: starts everything below |
| `debug/DebugClueController.java`, `debug/CluePicker*.java`, `debug/Clue*.java` | The clue picker and its world map icons |
| `debug/TestToolsPanel.java` | The test tools panel and its list of test cases |
| `TestTools.java` | What each button does, and the status text |
| `TestHooks.java` | The pretend items and STASH unit states, put in place from outside the plugin |
| `NoPlaceClue.java` | A test clue with no place |
| `ActivityLog.java` | Writes what the plugin does to a log file |
| `Peek.java` | Reads, sets and calls private members by reflection |

### Panel sections

**Test case.** A list of features to try (hot/cold, keys, kill outlines, STASH outlines). Choosing one ticks its
clue in the picker and shows what to do and what you should see. Add your own by adding a `Case` to `CASES` in
`TestToolsPanel` (feature name, title, the start of the clue's text in the picker, and what to look for).

**Pretend I carry.** Adds items to what Shortest Clue thinks is in your inventory: the current step's key, the
current step's items, the barbarian spirit's mangled bones, or any item by id or tradeable item name.
"Clear pretend items" removes them.

**STASH unit of this emote clue.** Pretends the current emote step's STASH unit is built and filled, built and
empty, unknown or not built ("As the game says" goes back to the real state). "Pick clue: nearest STASH unit"
picks the emote clue whose unit is closest to you. "Take the items out" and "Put them back" act out using a
STASH unit, to test the reminder that sends you back to it. "Forget STASH units" clears what the plugin
remembers, as on a new install (its saved settings too).

**Hot/cold simulator.** Starts a pretend master or beginner hot/cold clue with a hidden random answer (or one of
the Wilderness spots, to test Wilderness routing) and pretends you carry the strange device.

- RuneLite's clue plugin holds the same pretend clue, so its possible-locations box, world map spots and dig tiles
  behave as with a real device.
- "Feel the device here" puts the message the real device would give into your chat box (on your computer only).
  Both RuneLite's clue plugin and Shortest Clue read it as a real reading.
- With **Feel automatically on the Feel tile** ticked, standing on the tile Shortest Clue marks "Feel" does the
  same, so you can follow the plan by walking and teleporting only.
- "Show the answer" tells you where the casket is; "Stop the pretend hot/cold clue" ends it.

**Other.** "Pretend this clue has no place" swaps in a test clue with no place, to check what the plugin does with
a step it can't locate; untick it to get the clue back. "End the spirit's 3 minutes" skips the barbarian spirit's
wait at the pyre.

**What Shortest Clue is doing.** A live summary: the clue, the targets sent to Shortest Path, kill outlines, the
key on the map, items asked for, STASH unit and put-back state, the hot/cold plan, and anything being pretended.

### How the pretending works

Shortest Clue has no hooks for any of this. While the debug plugin is on:

- The pretend items are added to RuneLite's clue plugin's inventory list, which Shortest Clue reads, after each
  inventory change and before each of Shortest Clue's game ticks.
- Shortest Clue's STASH code sees the game client through a stand-in that adds the pretend items to the inventory
  and pretends the STASH units' built bits.
- Its map of filled STASH units answers with the pretended states, while what it saves stays the real states.

Turning the debug plugin off puts everything back.

### Activity log

While the debug plugin is on, it writes to `.runelite/shortest-clue-activity.log` in your home folder: Shortest
Clue's status whenever it changes, what it would do under each on/off combination of its three main settings, every
message to and from Shortest Path, and setting changes. Do a clue in game, then read the log to see what the plugin
did at each step. The file only grows; delete it whenever you like.
