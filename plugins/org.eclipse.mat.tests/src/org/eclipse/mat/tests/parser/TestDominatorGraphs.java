/*******************************************************************************
 * Copyright (c) 2026 Alibaba Group Holding Limited.
 *
 * This program and the accompanying materials are made available under
 * the terms of the Eclipse Public License 2.0 which accompanies this
 * distribution, and is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * AI Disclosure: This file was largely AI-generated. The AI-generated
 * portions are made available under CC0-1.0 and not subject to the
 * project's licence. The human contributor has reviewed and verified
 * that the code is correct.
 *
 * SPDX-License-Identifier: EPL-2.0 and CC0-1.0
 * Assisted-by: Qoder Ultimate
 *******************************************************************************/
package org.eclipse.mat.tests.parser;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import org.eclipse.mat.collect.BitField;
import org.eclipse.mat.collect.HashMapIntObject;
import org.eclipse.mat.parser.IObjectReader;
import org.eclipse.mat.parser.index.IIndexReader;
import org.eclipse.mat.parser.index.IndexManager;
import org.eclipse.mat.parser.model.XGCRootInfo;
import org.eclipse.mat.parser.model.XSnapshotInfo;
import org.eclipse.mat.snapshot.ISnapshot;
import org.eclipse.mat.util.IProgressListener;
import org.eclipse.mat.util.VoidProgressListener;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class TestDominatorGraphs {
    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void allNodesAreRoots() throws Exception {
        check(new int[][] { { 1, 2 }, { 2 }, { 0 } }, new int[] { 0, 1, 2 }, new int[] { -1, -1, -1 });
    }

    @Test
    public void singleRootAndSelfLoop() throws Exception {
        check(new int[][] { { 0, 0 } }, new int[] { 0 }, new int[] { -1 });
    }

    @Test
    public void diamond() throws Exception {
        check(new int[][] { { 1, 2 }, { 3 }, { 3 }, { 4 }, {} }, new int[] { 0 },
                        new int[] { -1, 0, 0, 0, 3 });
    }

    @Test
    public void multipleRootsAndSharedDescendants() throws Exception {
        // Shared nodes belong to the virtual root; their descendants still need bucket and dominator updates.
        check(new int[][] { { 3 }, { 3 }, { 3 }, { 4 }, { 5 }, { 4 } }, new int[] { 0, 1, 2 },
                        new int[] { -1, -1, -1, -1, 3, 4 });
    }

    @Test
    public void rootsWithIncomingEdges() throws Exception {
        check(new int[][] { { 1, 2 }, { 0, 2 }, { 0, 1, 3 }, { 2, 3 } }, new int[] { 0, 1 },
                        new int[] { -1, -1, -1, 2 });
    }

    @Test
    public void cyclesAndDuplicateEdges() throws Exception {
        check(new int[][] { { 1 }, { 1, 2, 2 }, { 1, 3 }, { 2, 3 } }, new int[] { 0 },
                        new int[] { -1, 0, 1, 2 });
    }

    @Test
    public void disconnectedComponentsKeptAsRoots() throws Exception {
        // GarbageCleaner promotes retained unreachable components to GC roots before dominator calculation.
        check(new int[][] { { 1 }, {}, { 3 }, { 2 } }, new int[] { 0, 2 },
                        new int[] { -1, 0, -1, 2 });
    }

    @Test
    public void highFanInAndPredecessorOrder() throws Exception {
        int[][] outbound = new int[128][];
        outbound[0] = new int[] { 2 };
        outbound[1] = new int[] { 2 };
        outbound[2] = new int[125];
        for (int i = 3; i < outbound.length; i++) {
            outbound[2][i - 3] = i;
            outbound[i] = new int[] { 2, i };
        }
        int[] expected = new int[outbound.length];
        Arrays.fill(expected, 2);
        expected[0] = expected[1] = expected[2] = -1;
        for (int seed = 0; seed < 3; seed++) {
            check(outbound, new int[] { 0, 1 }, expected, new Random(seed));
        }
    }

    @Test
    public void randomGraphsAgainstFixedPointOracle() throws Exception {
        Random random = new Random(72002);
        for (int trial = 0; trial < 128; trial++) {
            int count = 1 + random.nextInt(24);
            int[][] outbound = new int[count][];
            List<Integer> roots = new ArrayList<Integer>();
            roots.add(0);
            for (int i = 0; i < count; i++) {
                if (i > 0 && random.nextInt(5) == 0) {
                    roots.add(i);
                }
                List<Integer> edges = new ArrayList<Integer>();
                // The chain makes every object reachable; extra edges add cycles, self-loops, duplicates and high fan-in.
                if (i + 1 < count) {
                    edges.add(i + 1);
                }
                int edgeCount = trial % 4 == 0 ? count : random.nextInt(8);
                for (int j = 0; j < edgeCount; j++) {
                    edges.add(random.nextInt(count));
                }
                Collections.shuffle(edges, random);
                outbound[i] = toArray(edges);
            }
            check(outbound, toArray(roots), null, random);
        }
    }

    @Test
    public void cancellationDuringDominatorCalculation() throws Exception {
        int[][] outbound = new int[1001][];
        for (int i = 0; i < outbound.length; i++) {
            outbound[i] = i + 1 < outbound.length ? new int[] { i + 1 } : new int[0];
        }
        try {
            check(outbound, new int[] { 0 }, null, new Random(0), new VoidProgressListener() {
                @Override
                public boolean isCanceled() {
                    return true;
                }
            });
            fail("Dominator calculation should respond to cancellation");
        } catch (IProgressListener.OperationCanceledException expected) {
            // Preserve the cancellation exception contract of the production algorithm.
        }
    }

    private void check(int[][] outbound, int[] roots, int[] expected) throws Exception {
        check(outbound, roots, expected, new Random(0));
    }

    private void check(int[][] outbound, int[] roots, int[] expected, Random random) throws Exception {
        check(outbound, roots, expected, random, new VoidProgressListener());
    }

    private void check(int[][] outbound, int[] roots, int[] expected, Random random, IProgressListener listener)
                    throws Exception {
        int[][] inbound = transpose(outbound, random);
        int[] oracle = dominators(inbound, roots);
        if (expected != null) {
            assertArrayEquals("Hand-written expectation versus independent oracle", expected, oracle);
        }

        int count = outbound.length;
        XSnapshotInfo info = new XSnapshotInfo();
        File directory = temporaryFolder.newFolder();
        info.setPrefix(new File(directory, "graph.").getAbsolutePath());
        info.setNumberOfObjects(count);
        info.setUsedHeapSize(8L * count * (count + 1) / 2);
        IndexManager manager = new IndexManager();
        manager.inbound = reader(IIndexReader.IOne2ManyObjectsIndex.class, inbound);
        manager.outbound = reader(IIndexReader.IOne2ManyIndex.class, outbound);
        manager.a2s = reader(IIndexReader.IOne2SizeIndex.class, outbound);
        manager.idx = reader(IIndexReader.IOne2LongIndex.class, outbound);
        manager.o2c = reader(IIndexReader.IOne2OneIndex.class, outbound);
        HashMapIntObject<XGCRootInfo[]> rootInfo = new HashMapIntObject<XGCRootInfo[]>();
        for (int root : roots) {
            rootInfo.put(root, new XGCRootInfo[0]);
        }
        BitField arrays = new BitField(count);
        for (int i = 0; i < count; i++) {
            arrays.set(i);
        }

        // Replace only graph inputs; run the real SnapshotImpl constructor, calculation and index writers.
        Class<?> type = IndexManager.class.getClassLoader().loadClass("org.eclipse.mat.parser.internal.SnapshotImpl");
        Constructor<?> constructor = type.getDeclaredConstructor(XSnapshotInfo.class, IObjectReader.class,
                        HashMapIntObject.class, HashMapIntObject.class, HashMapIntObject.class,
                        HashMapIntObject.class, BitField.class, IndexManager.class);
        constructor.setAccessible(true);
        IObjectReader objectReader = (IObjectReader) Proxy.newProxyInstance(getClass().getClassLoader(),
                        new Class<?>[] { IObjectReader.class }, (proxy, method, args) -> {
                            if ("open".equals(method.getName()) || "close".equals(method.getName())) {
                                return null;
                            }
                            throw new UnsupportedOperationException(method.getName());
                        });
        ISnapshot snapshot = (ISnapshot) constructor.newInstance(info, objectReader, new HashMapIntObject<>(),
                        rootInfo, new HashMapIntObject<>(), new HashMapIntObject<>(), arrays, manager);
        try {
            try {
                type.getMethod("calculateDominatorTree", IProgressListener.class).invoke(snapshot, listener);
            } catch (InvocationTargetException e) {
                if (e.getCause() instanceof Exception) {
                    throw (Exception) e.getCause();
                }
                throw new AssertionError("Production dominator calculation failed", e.getCause());
            }
            assertIndexes(manager, oracle);
            for (int i = 0; i < count; i++) {
                assertEquals("Immediate dominator through the public API", oracle[i], snapshot.getImmediateDominatorId(i));
            }
        } finally {
            snapshot.dispose();
        }

        // Reopen the generated indexes instead of checking only in-memory results.
        IndexManager reopened = new IndexManager();
        try {
            reopened.init(info.getPrefix());
            assertIndexes(reopened, oracle);
        } finally {
            reopened.close();
        }
    }

    private void assertIndexes(IndexManager manager, int[] expected) {
        assertEquals(expected.length, manager.dominator().size());
        for (int i = 0; i < expected.length; i++) {
            assertEquals("Dominator of object " + i, expected[i], manager.dominator().get(i) - 2);
            long retained = 0;
            for (int j = 0; j < expected.length; j++) {
                for (int ancestor = j; ancestor >= 0; ancestor = expected[ancestor]) {
                    if (ancestor == i) {
                        retained += 8L * (j + 1);
                        break;
                    }
                }
            }
            assertEquals("Retained size of object " + i, retained, manager.o2retained().get(i));
        }
        for (int parent = -1; parent < expected.length; parent++) {
            List<Integer> children = new ArrayList<Integer>();
            for (int i = 0; i < expected.length; i++) {
                if (expected[i] == parent) {
                    children.add(i);
                }
            }
            int[] actual = manager.dominated().get(parent + 1).clone();
            Arrays.sort(actual);
            assertArrayEquals("Dominated IDs of object " + parent, toArray(children), actual);
        }
    }

    private static <T> T reader(Class<T> type, int[][] data) {
        return type.cast(Proxy.newProxyInstance(TestDominatorGraphs.class.getClassLoader(), new Class<?>[] { type },
                        (proxy, method, args) -> {
                            switch (method.getName()) {
                                case "get":
                                    if (method.getReturnType() == int[].class) {
                                        return data[(Integer) args[0]];
                                    }
                                    throw new UnsupportedOperationException(method.getName());
                                case "getSize":
                                    return 8L * ((Integer) args[0] + 1);
                                case "size":
                                    return data.length;
                                case "unload":
                                case "close":
                                    return null;
                                default:
                                    throw new UnsupportedOperationException(method.getName());
                            }
                        }));
    }

    private static int[][] transpose(int[][] outbound, Random random) {
        List<List<Integer>> incoming = new ArrayList<List<Integer>>();
        for (int i = 0; i < outbound.length; i++) {
            incoming.add(new ArrayList<Integer>());
        }
        for (int i = 0; i < outbound.length; i++) {
            for (int target : outbound[i]) {
                incoming.get(target).add(i);
            }
        }
        int[][] inbound = new int[outbound.length][];
        for (int i = 0; i < inbound.length; i++) {
            Collections.shuffle(incoming.get(i), random);
            inbound[i] = toArray(incoming.get(i));
        }
        return inbound;
    }

    private static int[] dominators(int[][] inbound, int[] roots) {
        int count = inbound.length;
        BitSet rootSet = new BitSet(count);
        for (int root : roots) {
            rootSet.set(root);
        }
        BitSet[] sets = new BitSet[count + 1];
        sets[count] = new BitSet(count + 1);
        sets[count].set(count);
        for (int i = 0; i < count; i++) {
            sets[i] = new BitSet(count + 1);
            sets[i].set(0, count + 1);
        }
        boolean changed;
        do {
            changed = false;
            for (int i = 0; i < count; i++) {
                BitSet next = new BitSet(count + 1);
                next.set(0, count + 1);
                if (rootSet.get(i)) {
                    next.and(sets[count]);
                }
                for (int predecessor : inbound[i]) {
                    next.and(sets[predecessor]);
                }
                next.set(i);
                if (!next.equals(sets[i])) {
                    sets[i] = next;
                    changed = true;
                }
            }
        } while (changed);

        int[] result = new int[count];
        Arrays.fill(result, -1);
        for (int i = 0; i < count; i++) {
            int depth = 0;
            for (int candidate = sets[i].nextSetBit(0); candidate >= 0;
                            candidate = sets[i].nextSetBit(candidate + 1)) {
                if (candidate != i && sets[candidate].cardinality() > depth) {
                    result[i] = candidate == count ? -1 : candidate;
                    depth = sets[candidate].cardinality();
                }
            }
            if (depth == 0) {
                fail("Object is unreachable and violates the dominator input precondition: " + i);
            }
        }
        return result;
    }

    private static int[] toArray(List<Integer> values) {
        int[] result = new int[values.size()];
        for (int i = 0; i < result.length; i++) {
            result[i] = values.get(i);
        }
        return result;
    }
}
