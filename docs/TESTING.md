# Testing Shortest Clue

There are three ways to check the plugin, from quickest to most thorough:

1. **Automated tests** (`./gradlew test`): no game needed.
2. **The debug clue picker**: in this branch, built into the plugin, off by default.
3. **The test tools panel**: on the separate `test-tools` branch only. It pretends items, STASH unit states and
   a whole hot/cold clue, so each feature can be tried in game without owning the real clue or items.

None of these send anything to the game server. They only change what Shortest Clue (and, for the hot/cold
simulator, RuneLite's own clue plugin) believes about your clue, items and STASH units.

## 1. Automated tests

```
./gradlew test
```

Most tests check one piece of logic against RuneLite's own clue data (key steps, kill places, items needed,
STASH units, settings). Two are worth knowing about:

- `HotColdSimulationTest` plays every master and every beginner hot/cold clue to the end, once with each spot
  as the answer, using the same planner the plugin uses. The readings come from the answer's distance and
  RuneLite's own hot/cold solver narrows the spots. It prints a summary line per clue type (spots, unsolved,
  readings, steps, teleports and rough ticks per clue). Run it with `./gradlew test --tests '*HotColdSimulation*' -i`
  to see the numbers; use it to compare a change to `HotColdPlanner` before and after.
- `PluginInjectionTest` checks the plugin injects no other plugin (since RuneLite 1.13.1 that stops it loading).

## 2. Running the plugin in a development client

`src/test/java/com/shortestclue/ShortestCluePluginTest.java` has a `main` method that starts RuneLite with
Shortest Clue built in, as in RuneLite's example plugin template. In IntelliJ:

1. Open the project (it is a normal Gradle project).
2. Run `ShortestCluePluginTest.main` with the VM option `-ea` and the program argument `--developer-mode`.
   Developer mode is needed for the hot/cold simulator (it uses RuneLite's `::clue` developer command).
3. In that client, install **Shortest Path** from the Plugin Hub if it isn't already: Shortest Clue only
   computes targets and asks Shortest Path to draw the path.

## 3. The debug clue picker (this branch)

In Shortest Clue's settings, under **Debug**:

- **Show debug clue picker** adds a "Shortest Clue debug" sidebar panel listing every clue RuneLite knows.
  Ticking one makes Shortest Clue path to it as if it were your current clue. Untick it to go back to your real
  clue.
- **Show clue icons on world map** (while the picker is open) draws an icon on the world map at each clue in
  the picker's current filter. Clicking an icon makes that clue the pretend clue.

Reading a real clue, or picking a new one up, drops the pretend clue, so a forgotten picker choice never hides
your real one. Turning the picker setting off drops it too.

## 4. The test tools panel (`test-tools` branch)

The `test-tools` branch is this branch plus one commit that adds the test tools. Check it out and run the
client as in section 2. With **Show debug clue picker** on, a second, grey sidebar icon "Shortest Clue TEST
TOOLS" appears next to the picker's.

The test code is kept apart from the plugin so it never ships on the Plugin Hub:

| File | What it is |
|---|---|
| `debug/TestToolsPanel.java` | The sidebar panel and its list of test cases |
| `TestTools.java` | What each button does |
| `TestHooks.java` | The pretend state (items carried, STASH unit states, "no place") the plugin reads |
| `ActivityLog.java` | Writes what the plugin does to a log file |
| Small `test...` methods in `ShortestCluePlugin`, `HotColdHelper`, `StashUnits`, `StashReturn`, `StashOutline`, `KillOutlines` | Read-only views and resets for the panel |
| `debug/TestToolsPanelTest.java` | Checks every test case still finds its clue in the picker |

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

- RuneLite's clue plugin holds the same pretend clue (through `::clue`), so its possible-locations box, world map
  spots and dig tiles behave as with a real device.
- "Feel the device here" puts the message the real device would give into your chat box (on your computer only).
  Both RuneLite's clue plugin and Shortest Clue read it as a real reading.
- With **Feel automatically on the Feel tile** ticked, standing on the tile Shortest Clue marks "Feel" does the
  same, so you can follow the plan by walking and teleporting only.
- "Show the answer" tells you where the casket is; "Stop the pretend hot/cold clue" ends it (in RuneLite's clue
  plugin too).

**Other.** "Pretend this clue has no place" checks what the plugin does with a step it can't locate. "End the
spirit's 3 minutes" skips the barbarian spirit's wait at the pyre.

**What Shortest Clue is doing.** A live summary: the clue, the targets sent to Shortest Path, kill outlines, the
key on the map, items asked for, STASH unit and put-back state, the hot/cold plan, and anything being pretended.

### Activity log

While the test tools are in the build, Shortest Clue writes to `.runelite/shortest-clue-activity.log` in your
home folder: its status whenever it changes, what it would do under each on/off combination of its three main settings,
every message to and from Shortest Path, and setting changes. Do a clue in game, then read the log to see what
the plugin did at each step. The file only grows; delete it whenever you like.

### Keeping the branch up to date

The test tools are a single commit on top of the plugin. When the plugin changes:

```
git checkout test-tools
git rebase master
```

Conflicts are usually in the small `test...` methods or in the `TestHooks` lines inside `StashUnits` and
`ShortestCluePlugin`. Never merge `test-tools` into `master`: the plugin on the Plugin Hub must not contain it.
