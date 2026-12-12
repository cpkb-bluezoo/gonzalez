/*
 * ContentAutomaton.java
 * Copyright (C) 2026 Chris Burdess
 *
 * This file is part of Gonzalez, a streaming XML parser.
 * For more information please visit https://www.nongnu.org/gonzalez/
 *
 * Gonzalez is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Gonzalez is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Gonzalez.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.bluezoo.gonzalez;

import org.bluezoo.gonzalez.ElementDeclaration.ContentModel;
import org.bluezoo.gonzalez.ElementDeclaration.ContentModel.NodeType;
import org.bluezoo.gonzalez.ElementDeclaration.ContentModel.Occurrence;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The position automaton of an element content model (Glushkov's
 * construction). A <i>position</i> is one appearance of an element name in
 * the model, numbered from left to right, and the state of a match is the set
 * of positions that the latest child can have been matched at. For the
 * deterministic models that XML requires, that is always one position.
 *
 * <p>Which positions may follow which is not written out, since there can be
 * as many as the square of the number of names. It is read from the tree of
 * groups: after a position, what may come next is found by climbing from it
 * through the groups it can be the end of, looking at each level for the name
 * among the positions that can start what comes next there. The climb is
 * bounded by the limit on the nesting of groups, and finding a name costs
 * in proportion to the logarithm of how often it appears. The whole takes
 * space in proportion to the model. For a small model, which nearly all are,
 * what is found is also remembered in a table, so that it is found once.
 *
 * <p>An instance is immutable once made and serves every element of its
 * declaration; {@link Match} holds the state of matching one of them.
 *
 * @author <a href='mailto:dog@gnu.org'>Chris Burdess</a>
 */
final class ContentAutomaton {

    /** Above this many positions of one name, they are searched with a tree. */
    private static final int LINEAR_SEARCH = 16;

    /** Models of no more positions than this have a table of what follows. */
    private static final int TABLE_POSITIONS = 64;

    /** An element name or group of the model. */
    private static final class Node {
        Node parent;
        /** Where this is among the children of {@link #parent}. */
        int index;
        /** The root is at depth zero. */
        int depth;
        /** A sequence, rather than a choice. */
        boolean sequence;
        /** Followed by '*' or '+'. */
        boolean repeats;
        /** Matches no children at all. */
        boolean nullable;
        /** The positions within this node. */
        int start;
        int end;
        Node[] children;
        /** Sequences: the last child that each child can be followed by. */
        int[] reach;
        /** Sequences: the first and last children that must be matched. */
        int firstRequired;
        int lastRequired;
    }

    /** The positions of one name. */
    private static final class Positions {
        /** Which name this is, counting from zero. */
        int id;
        int[] list = new int[1];
        int count;
        /** The least {@code firstDepth} within each span of {@link #list},
         *  as a binary tree; null if the list is short. */
        int[] least;
    }

    private final Node root;
    private final Node[] leaves;
    /** For each position, the depth of the outermost node that can start with it. */
    private final int[] firstDepth;
    /** For each position, the depth of the outermost node that can end with it. */
    private final int[] lastDepth;
    private final Map<String, Positions> names = new HashMap<String, Positions>();
    private int height;
    /**
     * For a small model, a row for the start and one for each position, with
     * a cell for each name: zero if not yet looked for, -1 if the name cannot
     * come next, else one more than the only position it can be matched at.
     * Null for a large model.
     */
    private final byte[] table;

    ContentAutomaton(ContentModel model) {
        List<Node> found = new ArrayList<Node>();
        List<String> foundNames = new ArrayList<String>();
        root = build(model, null, 0, 0, found, foundNames);
        leaves = found.toArray(new Node[found.size()]);
        firstDepth = new int[leaves.length];
        lastDepth = new int[leaves.length];
        assign(root, 0, 0);
        for (int p = 0; p < leaves.length; p++) {
            String name = foundNames.get(p);
            Positions positions = names.get(name);
            if (positions == null) {
                positions = new Positions();
                positions.id = names.size();
                names.put(name, positions);
            } else if (positions.count == positions.list.length) {
                positions.list = Arrays.copyOf(positions.list, positions.count * 2);
            }
            positions.list[positions.count++] = p;
        }
        for (Positions positions : names.values()) {
            if (positions.count > LINEAR_SEARCH) {
                positions.least = new int[positions.count * 4];
                index(positions, 1, 0, positions.count);
            }
        }
        table = leaves.length <= TABLE_POSITIONS
                ? new byte[(leaves.length + 1) * names.size()] : null;
    }

    private Node build(ContentModel model, Node parent, int index, int depth,
            List<Node> found, List<String> foundNames) {
        Node node = new Node();
        node.parent = parent;
        node.index = index;
        node.depth = depth;
        node.start = found.size();
        height = Math.max(height, depth);
        Occurrence occurrence = model.occurrence;
        node.repeats = occurrence == Occurrence.ZERO_OR_MORE || occurrence == Occurrence.ONE_OR_MORE;
        boolean optional = occurrence == Occurrence.OPTIONAL || occurrence == Occurrence.ZERO_OR_MORE;
        if (model.type == NodeType.ELEMENT) {
            found.add(node);
            foundNames.add(model.elementName);
            node.nullable = optional;
        } else {
            node.sequence = model.type == NodeType.SEQUENCE;
            int count = model.children == null ? 0 : model.children.size();
            node.children = new Node[count];
            boolean all = true;
            boolean any = count == 0;
            for (int i = 0; i < count; i++) {
                Node child = build(model.children.get(i), node, i, depth + 1, found, foundNames);
                node.children[i] = child;
                all &= child.nullable;
                any |= child.nullable;
            }
            node.nullable = optional || (node.sequence ? all : any);
            if (node.sequence) {
                node.reach = new int[count];
                node.firstRequired = count;
                int required = count - 1;
                for (int i = count - 1; i >= 0; i--) {
                    node.reach[i] = required;
                    if (!node.children[i].nullable) {
                        required = i;
                        node.firstRequired = i;
                        if (node.lastRequired == 0) {
                            node.lastRequired = i;
                        }
                    }
                }
            }
        }
        node.end = found.size() - 1;
        return node;
    }

    /** Records how far out each position can start and end a node. */
    private void assign(Node node, int first, int last) {
        if (node.children == null) {
            firstDepth[node.start] = first;
            lastDepth[node.start] = last;
            return;
        }
        for (int i = 0; i < node.children.length; i++) {
            Node child = node.children[i];
            boolean starts = !node.sequence || i <= node.firstRequired;
            boolean ends = !node.sequence || i >= node.lastRequired;
            assign(child, starts ? first : child.depth, ends ? last : child.depth);
        }
    }

    private int index(Positions positions, int at, int from, int to) {
        int least;
        if (to - from == 1) {
            least = firstDepth[positions.list[from]];
        } else {
            int middle = (from + to) >>> 1;
            least = Math.min(index(positions, at * 2, from, middle),
                    index(positions, at * 2 + 1, middle, to));
        }
        positions.least[at] = least;
        return least;
    }

    /**
     * The state of matching the children of one element against the model.
     */
    final class Match {

        /** How many positions may be possible at once, or zero for any number. */
        private final int limit;

        /** How many positions the latest child can have been matched at; none
         *  before the first child. */
        private int count;
        /** The position, if there is just one. */
        private int only;
        /** The positions in order, if there are several. */
        private int[] several;
        /** The positions being found for the next child, in order. */
        private int[] found;
        private int foundCount;

        /** While climbing from several positions: by depth, what has been
         *  searched and climbed through already. */
        private int[] searched;
        private Node[] climbed;

        Match(int limit) {
            this.limit = limit;
        }

        /**
         * Matches the next child.
         *
         * @param name its element name
         * @return false if the model does not allow it here; the state is
         *         then unchanged
         */
        boolean accept(String name) {
            Positions positions = names.get(name);
            if (positions == null) {
                return false;
            }
            int cell = -1;
            if (table != null && count <= 1) {
                cell = (count == 0 ? 0 : only + 1) * names.size() + positions.id;
                int known = table[cell];
                if (known != 0) {
                    if (known < 0) {
                        return false;
                    }
                    only = known - 1;
                    count = 1;
                    return true;
                }
            }
            if (found == null) {
                found = new int[4];
            }
            foundCount = 0;
            if (count == 0) {
                search(positions, root.start, root.end, 0);
            } else {
                climb(positions);
            }
            if (cell >= 0 && foundCount <= 1) {
                table[cell] = (byte) (foundCount == 0 ? -1 : found[0] + 1);
            }
            if (foundCount == 0) {
                return false;
            }
            if (foundCount == 1) {
                only = found[0];
            } else {
                int[] swap = several;
                several = found;
                found = swap;
            }
            count = foundCount;
            return true;
        }

        /** Whether more positions are possible than the limit allows. */
        boolean isTooAmbiguous() {
            return limit > 0 && count > limit;
        }

        /** Whether the children so far are a whole match of the model. */
        boolean isComplete() {
            if (count == 0) {
                return root.nullable;
            }
            for (int i = 0; i < count; i++) {
                if (lastDepth[position(i)] == 0) {
                    return true;
                }
            }
            return false;
        }

        private int position(int i) {
            return count == 1 ? only : several[i];
        }

        /** Finds the positions of a name that may follow the current ones. */
        private void climb(Positions positions) {
            if (count > 1) {
                if (searched == null) {
                    searched = new int[height + 1];
                    climbed = new Node[height + 1];
                }
                Arrays.fill(searched, -1);
                Arrays.fill(climbed, null);
            }
            for (int i = 0; i < count; i++) {
                Node node = leaves[position(i)];
                while (true) {
                    int depth = node.depth;
                    if (count > 1) {
                        if (climbed[depth] == node) {
                            break;
                        }
                        climbed[depth] = node;
                    }
                    if (node.repeats) {
                        searchOnce(positions, node.start, node.end, depth);
                    }
                    Node parent = node.parent;
                    if (parent == null) {
                        break;
                    }
                    if (parent.sequence) {
                        int at = node.index;
                        if (at + 1 < parent.children.length) {
                            searchOnce(positions, parent.children[at + 1].start,
                                    parent.children[parent.reach[at]].end, depth);
                        }
                        if (at < parent.lastRequired) {
                            break;
                        }
                    }
                    node = parent;
                }
            }
        }

        /**
         * {@link #search}, leaving out what an earlier position has had
         * searched at the same depth. The current positions are in order, so
         * what is left is always beyond it.
         */
        private void searchOnce(Positions positions, int from, int to, int depth) {
            if (count > 1) {
                if (to <= searched[depth]) {
                    return;
                }
                from = Math.max(from, searched[depth] + 1);
                searched[depth] = to;
            }
            search(positions, from, to, depth);
        }

        /**
         * Adds the positions of a name, from {@code from} to {@code to}, that
         * can start a node at {@code depth} there.
         */
        private void search(Positions positions, int from, int to, int depth) {
            int a = lowerBound(positions, from);
            int b = lowerBound(positions, to + 1);
            if (positions.least != null) {
                search(positions, 1, 0, positions.count, a, b, depth);
                return;
            }
            for (int i = a; i < b; i++) {
                int position = positions.list[i];
                if (firstDepth[position] <= depth) {
                    add(position);
                }
            }
        }

        private void search(Positions positions, int at, int from, int to, int a, int b, int depth) {
            if (to <= a || from >= b || positions.least[at] > depth || full()) {
                return;
            }
            if (to - from == 1) {
                add(positions.list[from]);
                return;
            }
            int middle = (from + to) >>> 1;
            search(positions, at * 2, from, middle, a, b, depth);
            search(positions, at * 2 + 1, middle, to, a, b, depth);
        }

        /** Whether there is nothing to be learned from finding more. */
        private boolean full() {
            return limit > 0 && foundCount > limit;
        }

        /** Adds a position to those found, keeping them in order. */
        private void add(int position) {
            if (full()) {
                return;
            }
            int at = foundCount;
            if (foundCount > 0 && found[foundCount - 1] >= position) {
                at = Arrays.binarySearch(found, 0, foundCount, position);
                if (at >= 0) {
                    return;
                }
                at = -at - 1;
            }
            if (foundCount == found.length) {
                found = Arrays.copyOf(found, foundCount * 2);
            }
            System.arraycopy(found, at, found, at + 1, foundCount - at);
            found[at] = position;
            foundCount++;
        }
    }

    private static int lowerBound(Positions positions, int value) {
        int at = Arrays.binarySearch(positions.list, 0, positions.count, value);
        return at >= 0 ? at : -at - 1;
    }
}
