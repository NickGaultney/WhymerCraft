package com.whymertech.worldresetondeath.worlds;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Decides which of the blocks that players dug out come back. Mines fill up again. What stays open is:
 * <ul>
 * <li>anywhere close to something a player has built</li>
 * <li>the way between two of those places, and the way out of each</li>
 * <li>what players have asked to keep</li>
 * </ul>
 * Ores come back even there, as long as they're in a wall, floor or ceiling and not in the way.
 */
final class Regrowth {

    /** A block that was dug out. Ones that were next to open air or under the sky are where a mine can be entered. */
    record Hole(boolean ore, boolean bySky, boolean byCave) {}

    /** How far from something that's built a hole can start, and how far it stays open from there. */
    private static final int BUILT_NEARBY = 2;
    private static final int STAYS_OPEN = 10;
    /** How much room is left around the shortest way from one place to another. */
    private static final int PATH_WIDTH = 2;
    private static final int COMMON_RANGE = 3;
    private static final int COMMON_NEEDED = 12;

    private final Map<Long, Hole> holes;
    private final Map<Long, Kind> placed;
    private final Set<Long> open = new HashSet<>();

    /** Every place that stays open has a number. Connected ones point to each other. */
    private final List<Integer> parents = new ArrayList<>();
    private final Map<Long, Integer> placeOf = new HashMap<>();
    private final Map<Long, Long> cameFrom = new HashMap<>();

    private Regrowth(Map<Long, Hole> holes, Map<Long, Kind> placed) {
        this.holes = holes;
        this.placed = placed;
    }

    /** Returns the holes that should be filled in. */
    static Set<Long> plan(Map<Long, Hole> holes, Map<Long, Kind> placed, Set<Long> kept) {
        return new Regrowth(holes, placed).plan(kept);
    }

    private Set<Long> plan(Set<Long> kept) {
        Deque<Long> edge = openBuiltPlaces();
        connect(edge);
        for (long cell : kept) {
            if (holes.containsKey(cell)) open.add(cell);
        }

        Set<Long> filled = new HashSet<>(holes.keySet());
        filled.removeAll(open);
        fillOres(filled);
        filled.removeIf(cell -> placed.containsKey(cell) && placed.get(cell) != Kind.LIGHT);
        return filled;
    }

    // ---------------------------------------------------------------- Near buildings

    private Deque<Long> openBuiltPlaces() {
        Deque<Long> queue = new ArrayDeque<>();
        placed.forEach((cell, kind) -> {
            if (!kind.isBuilt() && !(kind == Kind.COMMON && isPartOfABuilding(cell))) return;
            forEachAround(cell, BUILT_NEARBY, near -> {
                if (holes.containsKey(near) && open.add(near)) {
                    placeOf.put(near, newPlace());
                    queue.add(near);
                }
            });
        });

        Deque<Long> all = new ArrayDeque<>(queue);
        for (int step = 0; step < STAYS_OPEN; step++) {
            for (int left = queue.size(); left > 0; left--) {
                long cell = queue.poll();
                for (long next : nextHoles(cell)) {
                    if (open.add(next)) {
                        placeOf.put(next, placeOf.get(cell));
                        queue.add(next);
                        all.add(next);
                    } else {
                        join(placeOf.get(cell), placeOf.get(next));
                    }
                }
            }
        }
        // The last ones may touch another place without having looked yet
        for (long cell : queue) {
            for (long next : nextHoles(cell)) {
                Integer other = placeOf.get(next);
                if (other != null) join(placeOf.get(cell), other);
            }
        }
        return all;
    }

    /** Also goes around corners in one step, so that it's as far to the corner of a room as to its walls. */
    private List<Long> nextHoles(long cell) {
        List<Long> next = new ArrayList<>(10);
        for (int side = 0; side < 6; side++) {
            long beside = Cells.side(cell, side);
            if (holes.containsKey(beside)) next.add(beside);
        }
        for (int x = -1; x <= 1; x += 2) {
            for (int z = -1; z <= 1; z += 2) {
                long corner = Cells.move(cell, x, 0, z);
                if (holes.containsKey(corner) && (holes.containsKey(Cells.move(cell, x, 0, 0)) || holes.containsKey(Cells.move(cell, 0, 0, z)))) next.add(corner);
            }
        }
        return next;
    }

    private boolean isPartOfABuilding(long cell) {
        int found = 0;
        for (int x = -COMMON_RANGE; x <= COMMON_RANGE; x++) {
            for (int y = -COMMON_RANGE; y <= COMMON_RANGE; y++) {
                for (int z = -COMMON_RANGE; z <= COMMON_RANGE; z++) {
                    if (placed.get(Cells.move(cell, x, y, z)) == Kind.COMMON && ++found == COMMON_NEEDED) return true;
                }
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- Ways between them

    /** Searches from all places at once. Where two searches meet, or one gets outside, is the shortest way. */
    private void connect(Deque<Long> queue) {
        Set<Integer> reachedSky = new HashSet<>();
        Set<Integer> reachedCave = new HashSet<>();
        Collection<Long> paths = new ArrayList<>();
        while (!queue.isEmpty()) {
            long cell = queue.poll();
            int place = placeOf.get(cell);
            Hole hole = holes.get(cell);
            if (hole.bySky() && reachedSky.add(find(place))) paths.add(cell);
            if (hole.byCave() && reachedCave.add(find(place))) paths.add(cell);

            for (int side = 0; side < 6; side++) {
                long next = Cells.side(cell, side);
                if (!holes.containsKey(next)) continue;
                Integer other = placeOf.putIfAbsent(next, place);
                if (other == null) {
                    cameFrom.put(next, cell);
                    queue.add(next);
                } else if (find(other) != find(place)) {
                    boolean sky = reachedSky.contains(find(other)) || reachedSky.contains(find(place));
                    boolean cave = reachedCave.contains(find(other)) || reachedCave.contains(find(place));
                    join(other, place);
                    if (sky) reachedSky.add(find(place));
                    if (cave) reachedCave.add(find(place));
                    paths.add(cell);
                    paths.add(next);
                }
            }
        }
        for (Long end : paths) {
            for (Long cell = end; cell != null; cell = cameFrom.get(cell)) {
                forEachAround(cell, PATH_WIDTH, near -> {
                    if (holes.containsKey(near)) open.add(near);
                });
            }
        }
    }

    private int newPlace() {
        parents.add(parents.size());
        return parents.size() - 1;
    }

    private int find(int place) {
        while (parents.get(place) != place) {
            parents.set(place, parents.get(parents.get(place)));
            place = parents.get(place);
        }
        return place;
    }

    private void join(int one, int other) {
        parents.set(find(one), find(other));
    }

    // ---------------------------------------------------------------- Ores

    /** Starts with the ends of each vein, because the middle of one that runs along a wall looks like it's in the way. */
    private void fillOres(Set<Long> filled) {
        Deque<Long> queue = new ArrayDeque<>();
        for (long cell : open) {
            if (holes.get(cell).ore()) queue.add(cell);
        }
        while (!queue.isEmpty()) {
            long cell = queue.poll();
            if (filled.contains(cell) || isInTheWay(cell, filled)) continue;
            filled.add(cell);
            for (int side = 0; side < 6; side++) {
                long next = Cells.side(cell, side);
                if (open.contains(next) && holes.get(next).ore()) queue.add(next);
            }
        }
    }

    private boolean isInTheWay(long cell, Set<Long> filled) {
        int room = holes.get(cell).byCave() ? 1 : 0; // It could be the way into a cave
        for (int side = 0; side < 6; side += 2) {
            long one = Cells.side(cell, side);
            long other = Cells.side(cell, side + 1);
            boolean oneOpen = open.contains(one) && !filled.contains(one);
            boolean otherOpen = open.contains(other) && !filled.contains(other);
            if (oneOpen && otherOpen) return true;
            if (oneOpen && !holes.get(one).ore() || otherOpen && !holes.get(other).ore()) room++;
        }
        return room > 1; // The corner of a room, or a doorway
    }

    private static void forEachAround(long cell, int range, java.util.function.LongConsumer action) {
        for (int x = -range; x <= range; x++) {
            for (int y = -range; y <= range; y++) {
                for (int z = -range; z <= range; z++) action.accept(Cells.move(cell, x, y, z));
            }
        }
    }
}
