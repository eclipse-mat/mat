/*******************************************************************************
 * Copyright (c) 2012, 2026 IBM Corporation.
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *    IBM Corporation - initial API and implementation
 *    Jason Koch (Netflix, Inc) - fixes
 *******************************************************************************/
package org.eclipse.mat.tests.parser;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.Thread.UncaughtExceptionHandler;
import java.lang.ref.SoftReference;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReferenceArray;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.eclipse.mat.collect.ArrayIntCompressed;
import org.eclipse.mat.collect.ArrayLongCompressed;
import org.eclipse.mat.collect.IteratorInt;
import org.eclipse.mat.collect.IteratorLong;
import org.eclipse.mat.parser.index.IIndexReader;
import org.eclipse.mat.parser.index.IIndexReader.IOne2LongIndex;
import org.eclipse.mat.parser.index.IndexReader;
import org.eclipse.mat.parser.index.IndexWriter;
import org.eclipse.mat.parser.index.IndexWriter.Identifier;
import org.eclipse.mat.parser.index.IndexWriter.LongIndexCollector;
import org.eclipse.mat.parser.index.IndexWriter.LongIndexStreamer;
import org.junit.Ignore;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

@SuppressFBWarnings(value = "DMI_RANDOM_USED_ONLY_ONCE", justification = "Random is used with fixed seeds to assert test data consistency")
@RunWith(value = Parameterized.class)
public class TestIndex1to1
{
    // Size of array
    long N = 600000;
    // Increase this for the huge tests
    long MAXELEMENTS = 30000000L;
    long MAXELEMENTS2 = 30000000L;
    static final boolean verbose = false;

    @Parameters(name = "index size {0}")
    public static Collection<Object[]> data()
    {
        return Arrays.asList(new Object[][] {
                        { 0 },
                        { 6 },
                        // Test some boundary conditions for pages
                        { IndexWriter.PAGE_SIZE_INT - 1 }, 
                        { IndexWriter.PAGE_SIZE_INT },
                        { IndexWriter.PAGE_SIZE_INT + 1 },
                        { IndexWriter.PAGE_SIZE_INT * 2 - 1 },
                        { IndexWriter.PAGE_SIZE_INT * 2 },
                        { IndexWriter.PAGE_SIZE_INT * 2 + 1 },
                        // medium
                        { 1000 },
                        // <2G refs
                        {3000 * 600000},
                        // 2G refs
                        {Integer.MAX_VALUE},
        });
    }

    public TestIndex1to1(long n)
    {
        this.N = n;
    }

    @Test
    public void intIndexPageSizes() throws IOException
    {
        assumeTrue(N == 6);
        for (int pageSize : new int[] { IndexWriter.PAGE_SIZE_INT, 1_000_000, 7 })
        {
            File file = File.createTempFile("intIndexPageSizes", ".index"); //$NON-NLS-1$ //$NON-NLS-2$
            try
            {
                ArrayIntCompressed first = new ArrayIntCompressed(pageSize, 24, 0);
                first.set(0, 11);
                first.set(pageSize - 2, 23);
                first.set(pageSize - 1, 37);
                ArrayIntCompressed second = new ArrayIntCompressed(new int[] { 41, 59, 67 });
                // Write a full page, a partial last page and the index footer.
                try (DataOutputStream out = new DataOutputStream(new FileOutputStream(file)))
                {
                    out.write(first.toByteArray());
                    int secondStart = out.size();
                    out.write(second.toByteArray());
                    int pagesEnd = out.size();
                    out.writeLong(0);
                    out.writeLong(secondStart);
                    out.writeLong(pagesEnd);
                    out.writeInt(pageSize);
                    out.writeInt(pageSize + 3);
                }
                IndexReader.IntIndexReader reader = new IndexReader.IntIndexReader(file);
                try
                {
                    assertEquals(pageSize + 3, reader.size());
                    for (int round = 0; round < 2; round++)
                    {
                        assertEquals(11, reader.get(0));
                        assertEquals(37, reader.get(pageSize - 1));
                        assertEquals(41, reader.get(pageSize));
                        assertEquals(67, reader.get(pageSize + 2));
                        assertArrayEquals(new int[] { 23, 37 }, reader.getNext(pageSize - 2, 2));
                        assertArrayEquals(new int[] { 23, 37, 41, 59, 67 }, reader.getNext(pageSize - 2, 5));
                        assertArrayEquals(new int[] { 67 }, reader.getNext(pageSize + 2, 1));
                        assertArrayEquals(new int[0], reader.getNext(pageSize + 3, 0));
                        reader.unload();
                    }
                }
                finally
                {
                    reader.close();
                }
            }
            finally
            {
                Files.delete(file.toPath());
            }
        }
    }

    @Test
    public void longIndexPageSizes() throws IOException {
        assumeTrue(N == 6);
        File file = File.createTempFile("longIndexPageSizes", ".index"); //$NON-NLS-1$ //$NON-NLS-2$
        try {
            for (int pageSize : new int[] { IndexWriter.PAGE_SIZE_LONG, 500_000, 7 }) {
                ArrayLongCompressed first = new ArrayLongCompressed(pageSize, 62, 0);
                first.set(pageSize - 1, 1);
                try (DataOutputStream out = new DataOutputStream(new FileOutputStream(file))) {
                    out.write(first.toByteArray());
                    int secondStart = out.size();
                    out.write(new ArrayLongCompressed(new long[] { 3, 5 }).toByteArray());
                    int pagesEnd = out.size();
                    out.writeLong(0);
                    out.writeLong(secondStart);
                    out.writeLong(pagesEnd);
                    out.writeInt(pageSize);
                    out.writeInt(pageSize + 2);
                }
                IndexReader.LongIndexReader reader = new IndexReader.LongIndexReader(file);
                try {
                    assertEquals(1, reader.get(pageSize - 1));
                    assertEquals(3, reader.get(pageSize));
                    assertArrayEquals(new long[] { 1, 3, 5 }, reader.getNext(pageSize - 1, 3));
                    assertEquals(pageSize, reader.reverse(3));
                    assertEquals(-pageSize - 1, reader.reverse(2));
                } finally {
                    reader.close();
                }
            }
        } finally {
            Files.delete(file.toPath());
        }
    }

    @Test
    public void intPageCacheSlots() throws Exception
    {
        assumeTrue(N == 6);
        Field slotsField = IndexReader.IntIndexReader.class.getDeclaredField("pageSlots"); //$NON-NLS-1$
        slotsField.setAccessible(true);
        int formerLimit = 1 << 14;
        for (int pageCount : new int[] { 0, formerLimit, formerLimit + 1 }) {
            File file = File.createTempFile("intPageCacheSlots", ".index"); //$NON-NLS-1$ //$NON-NLS-2$
            try
            {
                try (DataOutputStream out = new DataOutputStream(new FileOutputStream(file)))
                {
                    long[] offsets = new long[pageCount + 1];
                    for (int page = 0; page < pageCount; page++)
                    {
                        offsets[page] = out.size();
                        out.write(new ArrayIntCompressed(new int[] { page + 1 }).toByteArray());
                    }
                    offsets[pageCount] = out.size();
                    for (long offset : offsets)
                        out.writeLong(offset);
                    out.writeInt(1);
                    out.writeInt(pageCount);
                }
                IndexReader.IntIndexReader reader = new IndexReader.IntIndexReader(file);
                try
                {
                    AtomicReferenceArray<?> slots = (AtomicReferenceArray<?>) slotsField.get(reader);
                    assertEquals(pageCount, slots.length());
                    assertEquals(pageCount, reader.size());
                    assertArrayEquals(new int[0], reader.getNext(pageCount, 0));
                    if (pageCount == 0)
                        continue;

                    final int last = pageCount - 1;
                    assertEquals(pageCount, reader.get(last));
                    SoftReference<?> ref = (SoftReference<?>) slots.get(last);
                    ref.clear();
                    assertEquals(pageCount, reader.get(last));
                    assertNotSame(ref, slots.get(last));
                    reader.unload();
                    assertNull(slots.get(last));

                    ExecutorService pool = Executors.newFixedThreadPool(4);
                    try
                    {
                        CountDownLatch start = new CountDownLatch(1);
                        List<Future<?>> reads = new ArrayList<>();
                        for (int worker = 0; worker < 4; worker++)
                        {
                            final int seed = worker;
                            reads.add(pool.submit(() -> {
                                start.await();
                                assertEquals(pageCount, reader.get(last));
                                Random random = new Random(seed);
                                for (int i = 0; i < 512; i++)
                                {
                                    int page = random.nextInt(last);
                                    assertArrayEquals(new int[] { page + 1, page + 2 }, reader.getNext(page, 2));
                                }
                                return null;
                            }));
                        }
                        start.countDown();
                        for (Future<?> read : reads)
                            read.get(15, TimeUnit.SECONDS);
                    }
                    finally
                    {
                        pool.shutdownNow();
                        assertTrue(pool.awaitTermination(15, TimeUnit.SECONDS));
                    }
                }
                finally
                {
                    reader.close();
                }
            }
            finally
            {
                Files.delete(file.toPath());
            }
        }
    }

    @Test
    public void intIndex1() throws IOException
    {
        assumeTrue(N < MAXELEMENTS);
        long n = N;
        int n2 = (int) Math.min(n, Integer.MAX_VALUE);
        IndexWriter.IntIndexCollector ic = new IndexWriter.IntIndexCollector(n2, 31);
        for (int i = 0; i < n2; ++i)
        {
            ic.set(i, i);
        }

        for (int i = 0; i < n2; ++i)
        {
            int jj = ic.get(i);
            if (i != jj)
                assertEquals(i, jj);
        }
        ic.close();
    }
    
    @Test
    public void intIndex2() throws IOException
    {
        assumeTrue(N < MAXELEMENTS2);
        File indexFile = File.createTempFile("int1_", ".index");
        long n = N;
        int n2 = (int) Math.min(n, Integer.MAX_VALUE);
        IndexWriter.IntIndexCollector ic = new IndexWriter.IntIndexCollector(n2, 31);
        for (int i = 0; i < n2; ++i)
        {
            ic.set(i, i);
        }

        try
        {
            IIndexReader.IOne2OneIndex i2 = ic.writeTo(indexFile);
            try
            {
                for (int i = 0; i < n2; ++i)
                {
                    int jj = i2.get(i);
                    if (i != jj)
                        assertEquals(i, jj);
                }
                if (n < Integer.MAX_VALUE)
                    assertEquals(n, i2.size());
            }
            finally
            {
                i2.close();
            }
        }
        finally
        {
            assertTrue(indexFile.delete());
        }
    }

    @Test
    public void intIndex3() throws IOException
    {
        assumeTrue(N < MAXELEMENTS);
        File indexFile = File.createTempFile("int1_", ".index");
        final long n = N;
        final int n2 = (int) Math.min(n, Integer.MAX_VALUE);
        IndexWriter.IntIndexStreamer ic = new IndexWriter.IntIndexStreamer();
        
        try
        {
            IIndexReader.IOne2OneIndex i2 = ic.writeTo(indexFile, new IteratorInt() {
                long i;
                public boolean hasNext()
                {
                    return i < n;
                }

                public int next()
                {
                    return (int)i++;
                }

            });
            try
            {
                for (int i = 0; i < n2; ++i)
                {
                    int in = i2.get(i);
                    if (i != in)
                        assertEquals(i, in);
                }
                if (n < Integer.MAX_VALUE)
                    assertEquals(n, i2.size());
            }
            finally
            {
                i2.close();
            }
            IndexReader.IntIndexReader ir = new IndexReader.IntIndexReader(indexFile);
            try
            {
                long i = 0;

                for (IteratorInt it = ir.iterator(); it.hasNext(); ++i) {
                    int in = it.next();
                    if (i != in)
                        assertEquals(i, in);
                }
                assertEquals(n, i);
                if (n < Integer.MAX_VALUE)
                    assertEquals(n, i2.size());
            }
            finally
            {
                ir.close();
            }
        }
        finally
        {
            assertTrue(indexFile.delete());
        }
    }

    @Test
    public void intIndex4() throws IOException
    {
        assumeTrue(N < MAXELEMENTS2);
        long n = N;
        int n2 = (int) Math.min(n, Integer.MAX_VALUE);
        IndexWriter.SizeIndexCollectorUncompressed ic = new IndexWriter.SizeIndexCollectorUncompressed(n2);
        for (int i = 0; i < n2; ++i)
        {
            long v = i;
            ic.set(i, v);
        }

        for (int i = 0; i < n2; ++i)
        {
            int jj = ic.get(i);
            if (i != jj)
                assertEquals(i, jj);
        }
    }

    @Test
    public void intIndex5() throws IOException
    {
        assumeTrue(N < MAXELEMENTS2);
        File indexFile = File.createTempFile("int1_", ".index");
        long n = N;
        int n2 = (int) Math.min(n, Integer.MAX_VALUE);
        IndexWriter.SizeIndexCollectorUncompressed ic = new IndexWriter.SizeIndexCollectorUncompressed(n2);
        for (int i = 0; i < n2; ++i)
        {
            ic.set(i, i);
        }

        try
        {
            IIndexReader.IOne2SizeIndex i2 = ic.writeTo(indexFile);
            try
            {
                for (int i = 0; i < n2; ++i)
                {
                    int jj = i2.get(i);
                    if (i != jj)
                        assertEquals(i, jj);
                }
                if (n < Integer.MAX_VALUE)
                    assertEquals(n, i2.size());
            }
            finally
            {
                i2.close();
            }
        }
        finally
        {
            assertTrue(indexFile.delete());
        }
    }

    @Test
    public void intIndex6() throws IOException
    {
        assumeTrue(N < MAXELEMENTS2);
        File indexFile = File.createTempFile("int1_", ".index");
        long n = N;
        int n2 = (int) Math.min(n, Integer.MAX_VALUE);
        IndexWriter.SizeIndexCollectorUncompressed ic = new IndexWriter.SizeIndexCollectorUncompressed(n2);
        for (int i = 0; i < n2; ++i)
        {
            ic.set(i, i);
        }

        try
        {
            IIndexReader.IOne2SizeIndex i2 = ic.writeTo(indexFile);
            i2.close();
            i2 = new IndexReader.SizeIndexReader(indexFile);
            try
            {
                for (int i = 0; i < n2; ++i)
                {
                    int jj = i2.get(i);
                    if (i != jj)
                        assertEquals(i, jj);
                }
                if (n < Integer.MAX_VALUE)
                    assertEquals(n, i2.size());
            }
            finally
            {
                i2.close();
            }
        }
        finally
        {
            assertTrue(indexFile.delete());
        }
    }

    @Test
    public void intIdentifier1()
    {
        assumeTrue(N < MAXELEMENTS2);
        Identifier id = new Identifier();
        for (int i = 0; 0 <= i && i < N; ++i)
        {
            id.add(i + 0l);
        }
        for (int i = 0; 0 <= i && i < N; ++i)
        {
            assertEquals(i + 0l, id.get(i));
        }
    }

    @Test
    public void intIdentifier2()
    {
        assumeTrue(N < MAXELEMENTS2);
        Identifier id = new Identifier();
        Random r = new Random(N);
        for (int i = 0; 0 <= i && i < N; ++i)
        {
            id.add(r.nextLong());
        }
        r = new Random(N);
        for (int i = 0; 0 <= i && i < N; ++i)
        {
            long l1 = r.nextLong();
            assertEquals(l1, id.get(i));
            assertEquals(l1, id.getNext(i, 1)[0]);
        }
    }

    @Test
    public void intIdentifier3()
    {
        assumeTrue(N < MAXELEMENTS2);
        Identifier id = new Identifier();
        Random r = new Random(N);
        for (int i = 0; 0 <= i && i < N; ++i)
        {
            id.add(r.nextLong());
        }
        r = new Random(N);
        for (IteratorLong l = id.iterator(); l.hasNext(); )
        {
            assertEquals(r.nextLong(), l.next());
        }
    }

    @Test
    public void intIdentifier4()
    {
        assumeTrue(N < MAXELEMENTS2);
        assumeTrue(N > 0);
        Identifier id = new Identifier();
        Random r = new Random(N);
        for (int i = 0; 0 <= i && i < N; ++i)
        {
            long l1 = r.nextLong();
            id.add(l1);
        }
        id.sort();
        r = new Random(N);
        for (IteratorLong l = id.iterator(); l.hasNext(); l.next())
        {
            long l1 = r.nextLong();
            int i = id.reverse(l1);
            assertEquals(l1, id.get(i));
            if (i > 0)
                assertTrue(id.get(i - 1) <= l1);
            if (i < id.size() - 1)
                assertTrue(l1 <= id.get(i + 1));
        }
    }

    /**
     * test sorting twice
     */
    @Test
    public void intIdentifier5()
    {
        assumeTrue(N < MAXELEMENTS2);
        assumeTrue(N > 0);
        Identifier id = new Identifier();
        Random r = new Random(N);
        for (int i = 0; 0 <= i && i < N; ++i)
        {
            long l1 = r.nextLong();
            id.add(l1);
        }
        id.sort();
        id.sort();
        r = new Random(N);
        for (IteratorLong l = id.iterator(); l.hasNext(); l.next())
        {
            long l1 = r.nextLong();
            int i = id.reverse(l1);
            assertEquals(l1, id.get(i));
            if (i > 0)
                assertTrue(id.get(i - 1) <= l1);
            if (i < id.size() - 1)
                assertTrue(l1 <= id.get(i + 1));
        }
    }

    @Test
    public void longIndexCollector1()
    {
        assumeTrue(N < MAXELEMENTS2);
        LongIndexCollector id = new LongIndexCollector((int)N, 63-Long.numberOfLeadingZeros(N-1));
        for (int i = 0; 0 <= i && i < N; ++i)
        {
            id.set(i, i + 0l);
        }
        for (int i = 0; 0 <= i && i < N; ++i)
        {
            assertEquals(i + 0l, id.get(i));
        }
    }

    @Test
    public void longIndexCollector2()
    {
        assumeTrue(N < MAXELEMENTS2);
        LongIndexCollector id = new LongIndexCollector((int)N, 63);
        Random r = new Random(N);
        for (int i = 0; 0 <= i && i < N; ++i)
        {
            id.set(i, r.nextLong());
        }
        r = new Random(N);
        for (int i = 0; 0 <= i && i < N; ++i)
        {
            long l1 = r.nextLong();
            assertEquals(l1, id.get(i));
            assertEquals(l1, id.getNext(i, 1)[0]);
        }
    }

    @Test
    public void longIndexCollector3()
    {
        assumeTrue(N < MAXELEMENTS2);
        LongIndexCollector id = new LongIndexCollector((int)N, 63);
        Random r = new Random(N);
        for (int i = 0; 0 <= i && i < N; ++i)
        {
            id.set(i, r.nextLong());
        }
        r = new Random(N);
        for (IteratorLong l = id.iterator(); l.hasNext(); )
        {
            assertEquals(r.nextLong(), l.next());
        }
    }

    @Test
    public void longIndexCollectorWriteToPageBoundary() throws IOException
    {
        assumeTrue(N == 6);
        int pageSize = IndexWriter.PAGE_SIZE_LONG;
        for (int size : new int[] { pageSize, pageSize + 1, 2 * pageSize })
        {
            File indexFile = File.createTempFile("longIndexPageBoundary", ".index"); //$NON-NLS-1$ //$NON-NLS-2$
            try
            {
                LongIndexCollector collector = new LongIndexCollector(size, 7);
                collector.set(0, 17);
                collector.set(size - 1, 73);
                collector.writeTo(indexFile).close();

                IOne2LongIndex reader = new IndexReader.LongIndexReader(indexFile);
                try
                {
                    assertEquals(size, reader.size());
                    assertEquals(17L, reader.get(0));
                    assertEquals(73L, reader.get(size - 1));
                }
                finally
                {
                    reader.close();
                }
            }
            finally
            {
                Files.delete(indexFile.toPath());
            }
        }
    }

    @Test
    public void longIndexCollector4()
    {
        assumeTrue(N < MAXELEMENTS2);
        assumeTrue(N > 0);
        LongIndexCollector id = new LongIndexCollector((int)N, 63);
        Random r = new Random(N);
        long l1 = 0;
        for (int i = 0; 0 <= i && i < N; ++i)
        {
            l1 += r.nextInt(Integer.MAX_VALUE) + 1L;
            id.set(i, l1);
        }
        //id.sort();
        r = new Random(N);
        l1 = 0;
        for (IteratorLong l = id.iterator(); l.hasNext(); l.next())
        {
            l1 += r.nextInt(Integer.MAX_VALUE) + 1L;
            int i = id.reverse(l1);
            assertEquals(l1, id.get(i));
            if (i > 0)
                assertTrue(id.get(i - 1) <= l1);
            if (i < id.size() - 1)
                assertTrue(l1 <= id.get(i + 1));
        }
    }

    /**
     * Multi-threaded reverse() test
     * Ignore as thread-safe reverse() not yet implemented for this class
     * @throws InterruptedException hardly ever
     * @throws Exception
     */
    @Ignore
    @Test
    public void longIndexCollector5() throws InterruptedException, Exception
    {
        assumeTrue(N < MAXELEMENTS2);
        assumeTrue(N > 0);
        final LongIndexCollector id = new LongIndexCollector((int) N, 63);
        Random r = new Random(N);
        // Create in ascending order
        long l1 = 0;
        for (int i = 0; 0 <= i && i < N; ++i)
        {
            l1 += r.nextInt(Integer.MAX_VALUE) + 1L;
            id.set(i, l1);
        }
        // Can't sort
        // id.sort();
        try
        {
            Runnable rn = new Runnable()
            {
                public void run()
                {
                    Random r = new Random(N);
                    long l1 = 0;
                    for (IteratorLong l = id.iterator(); l.hasNext(); l.next())
                    {
                        l1 += r.nextInt(Integer.MAX_VALUE) + 1L;
                        int i = id.reverse(l1);
                        assertEquals(l1, id.get(i));
                        if (i > 0)
                            assertTrue(id.get(i - 1) <= l1);
                        if (i < id.size() - 1)
                            assertTrue(l1 <= id.get(i + 1));
                    }
                }
            };
            int n = 16;
            Thread t[] = new Thread[n];
            final Throwable th[] = new Throwable[n];
            for (int i = 0; i < n; ++i)
            {
                t[i] = new Thread(rn);
                final int j = i;
                t[i].setUncaughtExceptionHandler(new UncaughtExceptionHandler()
                {
                    public void uncaughtException(Thread thread, Throwable throwable)
                    {
                        th[j] = throwable;
                    }
                });
            }
            for (int i = 0; i < n; ++i)
            {
                t[i].start();
            }
            for (int i = 0; i < n; ++i)
            {
                t[i].join();
            }
            for (int i = 0; i < n; ++i)
            {
                if (th[i] instanceof Exception)
                    throw (Exception) th[i];
            }
        }
        finally
        {
            id.unload();
        }
    }

    /**
     * Multi-threaded reverse() test
     * @throws InterruptedException when something strange happens
     * @throws Exception when it fails
     */
    @Test
    public void longIndex1NReader() throws InterruptedException, Exception
    {
        assumeTrue(N < MAXELEMENTS2);
        assumeTrue(N > 0);
        final Identifier id = new Identifier();
        Random r = new Random(N);
        // Create in ascending order
        long l1 = 0;
        for (int i = 0; 0 <= i && i < N; ++i)
        {
            l1 += r.nextInt(Integer.MAX_VALUE) + 1L;
            id.add(l1);
        }
        id.sort();
        File f = File.createTempFile("longIndex1NReader", ".tmp"); //$NON-NLS-1$ //$NON-NLS-2$
        final IOne2LongIndex lis = (new LongIndexStreamer()).writeTo(f, id.iterator());
        try
        {
            Runnable rn = new Runnable()
            {
                public void run()
                {
                    Random r = new Random(N);
                    long l1 = 0;
                    for (IteratorLong l = id.iterator(); l.hasNext(); l.next())
                    {
                        l1 += r.nextInt(Integer.MAX_VALUE) + 1L;
                        int i = lis.reverse(l1);
                        assertEquals(l1, lis.get(i));
                        if (i > 0)
                            assertTrue(lis.get(i - 1) <= l1);
                        if (i < lis.size() - 1)
                            assertTrue(l1 <= lis.get(i + 1));
                    }
                }
            };
            int n = 16;
            Thread t[] = new Thread[n];
            final Throwable th[] = new Throwable[n];
            for (int i = 0; i < n; ++i)
            {
                t[i] = new Thread(rn);
                final int j = i;
                t[i].setUncaughtExceptionHandler(new UncaughtExceptionHandler()
                {
                    public void uncaughtException(Thread thread, Throwable throwable)
                    {
                        th[j] = throwable;
                    }
                });
            }
            for (int i = 0; i < n; ++i)
            {
                t[i].start();
            }
            for (int i = 0; i < n; ++i)
            {
                t[i].join();
            }
            for (int i = 0; i < n; ++i)
            {
                if (th[i] instanceof Exception)
                    throw (Exception) th[i];
            }
        }
        finally
        {
            lis.close();
            assertTrue(f.delete());
        }
    }
}
