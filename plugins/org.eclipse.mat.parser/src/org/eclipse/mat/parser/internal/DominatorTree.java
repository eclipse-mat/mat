/*******************************************************************************
 * Copyright (c) 2008, 2013 SAP AG and IBM Corporation.
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *    SAP AG - initial API and implementation
 *    IBM Corporation - allow larger resize of arrays 
 *    Yi Yang (Alibaba) - stop scanning when the semidominator reaches the virtual root
 *******************************************************************************/
package org.eclipse.mat.parser.internal;

import java.io.IOException;
import java.util.Arrays;

import org.eclipse.mat.SnapshotException;
import org.eclipse.mat.collect.ArrayUtils;
import org.eclipse.mat.collect.BitField;
import org.eclipse.mat.collect.IteratorInt;
import org.eclipse.mat.collect.IteratorLong;
import org.eclipse.mat.parser.index.IIndexReader;
import org.eclipse.mat.parser.index.IndexManager;
import org.eclipse.mat.parser.index.IndexWriter;
import org.eclipse.mat.parser.index.IndexManager.Index;
import org.eclipse.mat.parser.internal.util.IntStack;
import org.eclipse.mat.util.IProgressListener;
import org.eclipse.mat.util.SimpleMonitor;

public class DominatorTree
{

    public static void calculate(SnapshotImpl snapshot, IProgressListener listener) throws SnapshotException,
                    IOException
    {
        new Calculator(snapshot, listener).compute();
    }

    static class Calculator
    {
        SnapshotImpl snapshot;
        SimpleMonitor monitor;
        IIndexReader.IOne2ManyIndex inboundIndex;
        IIndexReader.IOne2ManyIndex outboundIndex;

        int[] gcRootsArray;
        private BitField gcRootsSet;

        int[] bucket;
        private int r, n;
        private int[] dom;
        private int[] parent;
        private int[] anchestor;
        private int[] vertex;
        private int[] label;
        private int[] semi;

        // dominator tree children, grouped by dominator
        private int[] childEnd;
        private int[] children;
        private int maxChildren;

        private static int ROOT_VALUE = -1;
        private static int[] ROOT_VALUE_ARR = new int[] { ROOT_VALUE };
        private static final int[] EMPTY = new int[0];
        private static final int TEMP_ARR_LENGTH = 1000000;

        public Calculator(SnapshotImpl snapshot, IProgressListener listener) throws SnapshotException
        {

            this.snapshot = snapshot;
            inboundIndex = snapshot.getIndexManager().inbound();
            outboundIndex = snapshot.getIndexManager().outbound();
            this.monitor = new SimpleMonitor(Messages.DominatorTree_CalculatingDominatorTree, listener, new int[] {
                            300, 300, 200, 200, 200 });
            gcRootsArray = snapshot.getGCRoots();
            gcRootsSet = new BitField(snapshot.getSnapshotInfo().getNumberOfObjects());
            for (int id : gcRootsArray)
            {
                gcRootsSet.set(id);
            }

            IndexManager manager = this.snapshot.getIndexManager();
            try
            {
                manager.a2size().unload();
                manager.o2address().unload();
                manager.o2class().unload();
            }
            catch (IOException e)
            {
                throw new SnapshotException(e);
            }

            n = snapshot.getSnapshotInfo().getNumberOfObjects() + 1;
            r = 1;

            parent = new int[n + 1];
            anchestor = new int[n + 1];
            vertex = new int[n + 1];
            label = new int[n + 1];
            semi = new int[n + 1];

            /*
             * Allocate these up front, to check for early OOM, but then free
             * so that dfs() can use the space for outbound index caching.  
             */
            dom = new int[n + 1];
            bucket = new int[n + 1];
            dom = null;
            bucket = null;
        }

        public void compute() throws IOException, SnapshotException, IProgressListener.OperationCanceledException
        {
            IProgressListener progressListener0 = this.monitor.nextMonitor();
            progressListener0.beginTask(Messages.DominatorTree_DominatorTreeCalculation, 3);

            n = 0;
            dfs(r);

            outboundIndex.unload();

            IProgressListener progressListener = this.monitor.nextMonitor();
            progressListener.beginTask(Messages.DominatorTree_ComputingDominators, n / 1000);

            /*
             * Reallocate just before use. 
             */
            dom = new int[snapshot.getSnapshotInfo().getNumberOfObjects() + 2];
            bucket = new int[snapshot.getSnapshotInfo().getNumberOfObjects() + 2];

            Arrays.fill(bucket, -1);

            for (int i = n; i >= 2; i--)
            {
                int w = vertex[i];
                for (int v : getPredecessors(w))
                {
                    v += 2;
                    if (v < 0)
                        continue;
                    int u = eval(v);
                    if (semi[u] < semi[w])
                    {
                        semi[w] = semi[u];
                        // DFS number 1 is the lower bound
                        if (semi[w] == 1) {
                            break;
                        }
                    }
                }
                // add w to bucket(vertex(semi(w)))
                // create the bucket if needed
                bucket[w] = bucket[vertex[semi[w]]]; // serves as next(w)
                bucket[vertex[semi[w]]] = w; // serves as
                // first(vertex[semi[w]])
                link(parent[w], w);

                int v = bucket[parent[w]];
                while (v != -1)
                {
                    int u = eval(v);
                    if (semi[u] < semi[v])
                    {
                        dom[v] = u;
                    }
                    else
                    {
                        dom[v] = parent[w];
                    }
                    v = bucket[v]; // here bucket serves as next[]
                }
                bucket[parent[w]] = -1;
                // }
                if (i % 1000 == 0)
                {
                    if (progressListener.isCanceled())
                        throw new IProgressListener.OperationCanceledException();
                    progressListener.worked(1);
                }
            }

            for (int i = 2; i <= n; i++)
            {
                int w = vertex[i];
                if (dom[w] != vertex[semi[w]])
                {
                    dom[w] = dom[dom[w]];
                }
            }
            dom[r] = 0;

            progressListener.done();

            // vertex (DFS order) is still needed for the retained sizes,
            // vertex and bucket are then reused for the dominated index
            parent = anchestor = label = semi = null;
            inboundIndex.unload();

            if (progressListener0.isCanceled())
                throw new IProgressListener.OperationCanceledException();

            // pre-condition for index writing:
            // retainedSetIdx is still sorted by object id
            snapshot.getIndexManager().setReader(
                            IndexManager.Index.DOMINATOR,
                            new IndexWriter.IntIndexStreamer().writeTo(IndexManager.Index.DOMINATOR.getFile(snapshot
                                            .getSnapshotInfo().getPrefix()), new IteratorInt()
                            {
                                int nextIndex = 2;

                                public boolean hasNext()
                                {
                                    return nextIndex < dom.length;
                                }

                                public int next()
                                {
                                    return dom[nextIndex++];
                                }

                            }));

            long[] retainedSizes = calculateRetainedSizes();
            progressListener0.worked(1);

            groupChildrenByDominator();
            progressListener0.worked(1);

            if (progressListener0.isCanceled())
                throw new IProgressListener.OperationCanceledException();

            writeIndexFiles(retainedSizes);
            progressListener0.done();

        }

        private void dfs(int root) throws UnsupportedOperationException
        {
            IProgressListener progressListener = this.monitor.nextMonitor();
            progressListener.beginTask(Messages.DominatorTree_DepthFirstSearch, snapshot.getSnapshotInfo()
                            .getNumberOfObjects() >> 16);

            // a stack for each parameter - stack code is inlined for
            // performance
            // currentElementStack - for v, successorsStack - for the successors
            // array,
            // currentSuccessorStack - for the index in the array
            int capacity = 2047; // capacity for the arrays - allows resize up to 2047<<20
            int size = 0; // one size for all arrays
            int[] currentElementStack = new int[capacity];
            int[] currentSuccessorStack = new int[capacity];
            Object[] successorsStack = new Object[capacity];

            int v = root;
            int[] successors = gcRootsArray;
            int currentSuccessor = 0;

            // push the initial values
            currentElementStack[size] = root;
            successorsStack[size] = successors;
            currentSuccessorStack[size] = currentSuccessor;
            size++;

            while (size > 0)
            {
                v = currentElementStack[size - 1];
                successors = (int[]) successorsStack[size - 1];
                currentSuccessor = currentSuccessorStack[size - 1];

                if (semi[v] == 0)
                {
                    n = n + 1;
                    semi[v] = n;
                    vertex[n] = v;
                    label[v] = v;
                    anchestor[v] = 0;
                }

                if (currentSuccessor < successors.length)
                {
                    int w = successors[currentSuccessor++] + 2;
                    currentSuccessorStack[size - 1] = currentSuccessor; // update
                    // the top
                    // value

                    // push the next unvisited successor
                    if (semi[w] == 0)
                    {
                        parent[w] = v;
                        successors = outboundIndex.get(w - 2); // get the
                        // successors of w

                        /* start push() */
                        // is expanding needed?
                        if (size == capacity)
                        {
                            int newCapacity = capacity << 1;
                            // resize currentElementStack
                            int[] newArr = new int[newCapacity];
                            System.arraycopy(currentElementStack, 0, newArr, 0, capacity);
                            currentElementStack = newArr;

                            // resize currentSuccessorStack
                            newArr = new int[newCapacity];
                            System.arraycopy(currentSuccessorStack, 0, newArr, 0, capacity);
                            currentSuccessorStack = newArr;

                            // resize successorsStack
                            Object[] newSuccessorsArr = new Object[newCapacity];
                            System.arraycopy(successorsStack, 0, newSuccessorsArr, 0, capacity);
                            successorsStack = newSuccessorsArr;

                            capacity = newCapacity;

                        }
                        currentElementStack[size] = w;
                        successorsStack[size] = successors;
                        currentSuccessorStack[size] = 0;
                        size++;
                        /* end push() */

                        // report progress
                        if ((n & 0xffff) == 0)
                        {
                            if (progressListener.isCanceled())
                                throw new IProgressListener.OperationCanceledException();
                            progressListener.worked(1);
                        }
                    }
                }
                else
                {
                    // this one acts as a pop() for all tree stacks
                    size--;
                }
            }

            progressListener.done();

        }

        // gets retained set idx and returns the real indexes
        private int[] getPredecessors(int v)
        {
            v -= 2;
            // for the GC roots return the artificial root
            if (gcRootsSet.get(v))
            {
                return ROOT_VALUE_ARR;
            }
            else
            {
                return inboundIndex.get(v);
            }
        }

        private void compress(int v)
        {
            IntStack stack = new IntStack();
            while (anchestor[anchestor[v]] != 0) // is ancestor[v] a root in
            // the
            // forest?
            {
                stack.push(v);
                v = anchestor[v];
            }
            while (stack.size() > 0)
            {
                v = stack.pop();
                if (semi[label[anchestor[v]]] < semi[label[v]])
                {
                    label[v] = label[anchestor[v]];
                }
                anchestor[v] = anchestor[anchestor[v]];
            }
        }

        private int eval(int v)
        {
            if (anchestor[v] == 0)
            {
                return v;
            }
            else
            {
                compress(v);
                return label[v];
            }
        }

        private void link(int v, int w)
        {
            anchestor[w] = v;
        }

        /**
         * Calculates the retained size of every object in a single linear pass
         * and writes the retained size index.
         * <p>
         * The immediate dominator of a vertex is a proper ancestor of the vertex
         * in the DFS spanning tree, so it has a smaller DFS number. Visiting the
         * vertices in reverse DFS order therefore completes the retained size of
         * every vertex before it is added to its immediate dominator.
         *
         * @return the retained sizes, indexed by internal vertex number (object
         *         id + 2), slot 1 being the artificial root
         */
        private long[] calculateRetainedSizes() throws SnapshotException, IOException {
            int numberOfObjects = snapshot.getSnapshotInfo().getNumberOfObjects();

            IProgressListener progressListener = this.monitor.nextMonitor();
            progressListener.beginTask(Messages.DominatorTree_CalculateRetainedSizes, numberOfObjects / 1000);

            long[] ts = new long[dom.length];

            // fill in object id order for sequential access to the size indices;
            // objects not reached by the DFS have no dominator and a retained size of 0
            for (int objectId = 0; objectId < numberOfObjects; objectId++) {
                if (dom[objectId + 2] != 0) {
                    ts[objectId + 2] = snapshot.getHeapSize(objectId);
                }
                if (objectId % 1000 == 0) {
                    if (progressListener.isCanceled()) {
                        throw new IProgressListener.OperationCanceledException();
                    }
                    progressListener.worked(1);
                }
            }
            for (int i = n; i >= 2; i--) {
                int w = vertex[i];
                ts[dom[w]] += ts[w];
            }

            final long[] retained = ts;
            snapshot.getIndexManager().setReader(
                            Index.O2RETAINED,
                            new IndexWriter.LongIndexStreamer().writeTo(IndexManager.Index.O2RETAINED.getFile(snapshot
                                            .getSnapshotInfo().getPrefix()), new IteratorLong() {
                                int nextIndex = 2;
                                public boolean hasNext() {
                                    return nextIndex < retained.length;
                                }
                                public long next() {
                                    return retained[nextIndex++];
                                }

                            }));

            progressListener.done();

            return ts;
        }

        /**
         * Groups the objects by immediate dominator with a counting sort instead
         * of sorting the whole dominator array. Children of a dominator end up
         * in object id order in <code>children[childEnd[d - 1] .. childEnd[d])</code>
         * where d is the internal vertex number of the dominator.
         * <p>
         * Reuses the no longer needed bucket and vertex arrays.
         */
        private void groupChildrenByDominator() {
            childEnd = bucket;
            bucket = null;

            Arrays.fill(childEnd, 0);
            for (int w = 2; w < dom.length; w++) {
                if (dom[w] != 0) {
                    childEnd[dom[w]]++;
                }
            }

            // counts to start positions
            int start = 0;
            for (int d = 0; d < childEnd.length; d++) {
                int count = childEnd[d];
                if (count > maxChildren) {
                    maxChildren = count;
                }
                childEnd[d] = start;
                start += count;
            }

            // the vertex array is no longer needed and big enough for all objects
            children = vertex;
            vertex = null;

            // start positions advance to end positions
            for (int w = 2; w < dom.length; w++) {
                int d = dom[w];
                if (d != 0) {
                    children[childEnd[d]++] = w - 2;
                }
            }
        }

        private void writeIndexFiles(long[] ts) throws IOException {
            IndexWriter.IntArray1NWriter writer = new IndexWriter.IntArray1NWriter(dom.length - 1,
                            IndexManager.Index.DOMINATED.getFile(snapshot.getSnapshotInfo().getPrefix()));

            int numberOfObjects = snapshot.getSnapshotInfo().getNumberOfObjects();

            IProgressListener progressListener = this.monitor.nextMonitor();
            progressListener.beginTask(Messages.DominatorTree_CreateDominatorsIndexFile, numberOfObjects / 1000);

            // temp arrays to pass for the radix sort
            int tempLength = Math.min(maxChildren, TEMP_ARR_LENGTH);
            long[] tempLongArray = tempLength > 1 ? new long[tempLength] : null;
            int[] tempIntArray = tempLength > 1 ? new int[tempLength] : null;

            for (int i = -1; i < numberOfObjects; i++) {
                // internal vertex number of the dominator, >= 1
                int d = i + 2;
                int from = childEnd[d - 1];
                int length = childEnd[d] - from;

                int[] successors;
                if (length == 0) {
                    successors = EMPTY;
                } else {
                    successors = new int[length];
                    System.arraycopy(children, from, successors, 0, length);
                    if (length > 1) {
                        sortByTotalSize(successors, ts, tempLongArray, tempIntArray);
                    }
                }
                writer.log(i + 1, successors);
                if (i % 1000 == 0) {
                    if (progressListener.isCanceled()) {
                        throw new IProgressListener.OperationCanceledException();
                    }
                    progressListener.worked(1);
                }
            }

            snapshot.getIndexManager().setReader(IndexManager.Index.DOMINATED, writer.flush());

            progressListener.done();

        }

        private static void sortByTotalSize(int[] objectIds, long[] ts, long[] tempLongArray, int[] tempIntArray) {
            int length = objectIds.length;

            // collect the total sizes of the objects
            long[] totalSizes = new long[length];
            for (int i = 0; i < length; i++) {
                totalSizes[i] = ts[objectIds[i] + 2];
            }

            // sort both arrays according to the total sizes
            if (tempLongArray == null || length > tempLongArray.length) {
                ArrayUtils.sortDesc(totalSizes, objectIds);
            } else {
                ArrayUtils.sortDesc(totalSizes, objectIds, tempLongArray, tempIntArray);
            }
        }
    }
}
