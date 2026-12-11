/*******************************************************************************
 * Copyright (c) 2008, 2026 SAP AG and IBM Corporation.
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *    SAP AG - initial API and implementation
 *    Andrew Johnson/IBM Corporation - test array overwrites, and different leading and trailing zeroes
 *    Jason Koch (Netflix, Inc) - fixes
 *******************************************************************************/
package org.eclipse.mat.tests.collect;

import static org.junit.Assert.assertEquals;

import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

import org.eclipse.mat.collect.ArrayIntCompressed;
import org.eclipse.mat.collect.ArrayLongCompressed;
import org.junit.Assert;
import org.junit.Test;

public class CompressedArraysTest
{
    static final long SEED = 1;
    @Test
    public void testIntArrayCompressed()
    {
        Random rand = ThreadLocalRandom.current();
        int INTS = 1024;
        int TESTS = 10;
        for (int i = 1; i <= INTS; i++)
        {
            for (int j = 0; j < TESTS; j++)
            {
                int[] ints = new int[i];
                for (int k = 0; k < ints.length; k++)
                    ints[k] = rand.nextInt();

                ArrayIntCompressed array = new ArrayIntCompressed(ints);
                byte[] bytes = array.toByteArray();
                ArrayIntCompressed array2 = new ArrayIntCompressed(bytes);
                int[] ints2 = new int[ints.length];
                for (int k = 0; k < ints.length; k++)
                {
                    ints2[k] = array2.get(k);
                }
                Assert.assertArrayEquals(ints, ints2);
            }
        }
    }

    @Test
    public void testLongArrayCompressed()
    {
        Random rand = ThreadLocalRandom.current();
        int LONGS = 1024;
        int TESTS = 10;
        for (int i = 1; i <= LONGS; i++)
        {
            for (int j = 0; j < TESTS; j++)
            {
                long[] longs = new long[i];
                for (int k = 0; k < longs.length; k++)
                    longs[k] = rand.nextLong() & 0x00ffffffffff7ff8L;

                ArrayLongCompressed array = new ArrayLongCompressed(longs);
                byte[] bytes = array.toByteArray();
                ArrayLongCompressed array2 = new ArrayLongCompressed(bytes);
                long[] longs2 = new long[longs.length];
                for (int k = 0; k < longs.length; k++)
                {
                    longs2[k] = array2.get(k);
                }
                Assert.assertArrayEquals(longs, longs2);
            }
        }
    }

    /**
     * Test that an array of written as ints can be read by the long reader
     */
    @Test
    public void testIntAndLongArrayCompressed()
    {
        Random rand = ThreadLocalRandom.current();
        int INTS = 1024;
        int TESTS = 10;
        for (int i = 1; i <= INTS; i++)
        {
            for (int j = 0; j < TESTS; j++)
            {
                int[] ints = new int[i];
                for (int k = 0; k < ints.length; k++)
                    ints[k] = rand.nextInt();

                ArrayIntCompressed array = new ArrayIntCompressed(ints);
                byte[] bytes = array.toByteArray();
                ArrayLongCompressed array2 = new ArrayLongCompressed(bytes);
                int[] ints2 = new int[ints.length];
                for (int k = 0; k < ints.length; k++)
                {
                    ints2[k] = (int)array2.get(k);
                }
                Assert.assertArrayEquals(ints, ints2);
            }
        }
    }

    
    /**
     * Test that an array of written as longs can be read by the int reader
     */
    @Test
    public void testLongAndIntArrayCompressed()
    {
        Random rand = ThreadLocalRandom.current();
        int INTS = 1024;
        int TESTS = 10;
        for (int i = 1; i <= INTS; i++)
        {
            for (int j = 0; j < TESTS; j++)
            {
                long[] longs = new long[i];
                for (int k = 0; k < longs.length; k++)
                    longs[k] = rand.nextLong() & 0xffffffffL;

                ArrayLongCompressed array = new ArrayLongCompressed(longs);
                byte[] bytes = array.toByteArray();
                ArrayIntCompressed array2 = new ArrayIntCompressed(bytes);
                long[] longs2 = new long[longs.length];
                for (int k = 0; k < longs.length; k++)
                {
                    longs2[k] = array2.get(k) & 0xffffffffL;
                }
                Assert.assertArrayEquals(longs, longs2);
            }
        }
    }

    /**
     * Test that we can overwrite values in the Array.
     * Also test every combination of leading and trailing zeroes.
     */
    @Test
    public void testIntArrayCompressedOverwrite()
    {
        Random rand = ThreadLocalRandom.current();
        int INTS = 100;
        for (int i = 1; i <= INTS; i++)
        {
            // size in bits
            for (int j1 = 1; j1 <= Integer.SIZE; j1++)
            {
                // trailing clear bits
                for (int j2 = 0; j1 + j2 <= Integer.SIZE; j2++)
                {
                    int[] ints = new int[i];
                    int order[] = new int[i];
                    for (int k = 0; k < ints.length; k++)
                    {
                        ints[k] = (rand.nextInt() >>> Integer.SIZE - j1) << j2;
                        order[k] = k;
                    }
                    // Shuffle order
                    for (int k = 0; k < order.length; ++k)
                    {
                        int l = rand.nextInt(order.length - k);
                        int t = order[k];
                        order[k] = order[l];
                        order[l] = t;
                    }

                    ArrayIntCompressed array = new ArrayIntCompressed(ints.length, Integer.SIZE - j1 - j2, j2);

                    // Random fill
                    for (int k = 0; k < order.length; ++k)
                    {
                        array.set(k, (rand.nextInt() >>> Integer.SIZE - j1) << j2);
                    }

                    String msg = "i=" + i + " j1=" + j1 + " j2=" + j2;
                    // Fill final values in random order
                    for (int k = 0; k < order.length; ++k)
                    {
                        int kx = order[k];
                        int prev = kx - 1 >= 0 ? array.get(kx - 1) : 0;
                        int next = kx + 1 < order.length ? array.get(kx + 1) : 0;
                        array.set(kx, ints[kx]);
                        int prev1 = kx - 1 >= 0 ? array.get(kx - 1) : 0;
                        int val = array.get(kx);
                        int next1 = kx + 1 < order.length ? array.get(kx + 1) : 0;
                        assertEquals(msg+" kx=" + kx, ints[kx], val);
                        assertEquals(msg+" prev kx=" + kx, prev, prev1);
                        assertEquals(msg+" next kx=" + kx, next, next1);
                    }
                    byte[] bytes = array.toByteArray();
                    int expectedLength = 2 + (j1 * ints.length + 7) / 8;
                    assertEquals(msg+" expected compressed length", expectedLength, bytes.length);
                    ArrayIntCompressed array2 = new ArrayIntCompressed(bytes);
                    int[] ints2 = new int[ints.length];
                    for (int k = 0; k < ints.length; k++)
                    {
                        ints2[k] = array2.get(k);
                    }
                    Assert.assertArrayEquals(msg, ints, ints2);
                }
            }
        }
    }

    /**
     * Test that we can overwrite values in the Array.
     * Also test every combination of leading and trailing zeroes.
     */
    @Test
    public void testLongArrayCompressedOverwrite()
    {
        Random rand = ThreadLocalRandom.current();
        int LONGS = 100;
        for (int i = 1; i <= LONGS; i++)
        {
            // size in bits
            for (int j1 = 1; j1 <= Long.SIZE; j1++)
            {
                // trailing clear bits
                for (int j2 = 0; j1 + j2 <= Long.SIZE; j2++)
                {
                    long[] longs = new long[i];
                    int order[] = new int[i];
                    for (int k = 0; k < longs.length; k++)
                    {
                        longs[k] = (rand.nextLong() >>> Long.SIZE - j1) << j2;
                        order[k] = k;
                    }
                    // Shuffle order
                    for (int k = 0; k < order.length; ++k)
                    {
                        int l = rand.nextInt(order.length - k);
                        int t = order[k];
                        order[k] = order[l];
                        order[l] = t;
                    }

                    ArrayLongCompressed array = new ArrayLongCompressed(longs.length, Long.SIZE - j1 - j2, j2);

                    // Random fill
                    for (int k = 0; k < order.length; ++k)
                    {
                        array.set(k, (rand.nextLong() >>> Long.SIZE - j1) << j2);
                    }

                    String msg = "i=" + i + " j1=" + j1 + " j2=" + j2;
                    // Fill final values in random order
                    for (int k = 0; k < order.length; ++k)
                    {
                        int kx = order[k];
                        long prev = kx - 1 >= 0 ? array.get(kx - 1) : 0;
                        long next = kx + 1 < order.length ? array.get(kx + 1) : 0;
                        array.set(kx, longs[kx]);
                        long prev1 = kx - 1 >= 0 ? array.get(kx - 1) : 0;
                        long val = array.get(kx);
                        long next1 = kx + 1 < order.length ? array.get(kx + 1) : 0;
                        assertEquals(msg+" kx=" + kx, longs[kx], val);
                        assertEquals(msg+" prev kx=" + kx, prev, prev1);
                        assertEquals(msg+" next kx=" + kx, next, next1);
                    }
                    byte[] bytes = array.toByteArray();
                    int expectedLength = 2 + (j1 * longs.length + 7) / 8;
                    assertEquals(msg+" expected compressed length", expectedLength, bytes.length);
                    ArrayLongCompressed array2 = new ArrayLongCompressed(bytes);
                    long[] longs2 = new long[longs.length];
                    for (int k = 0; k < longs.length; k++)
                    {
                        longs2[k] = array2.get(k);
                    }
                    Assert.assertArrayEquals(msg, longs, longs2);
                }
            }
        }
    }

    @Test
    public void testLongAutomaticWidthAndIndependentEncoding()
    {
        assertAutomaticLongEncoding(new long[0], 0, 0);
        assertAutomaticLongEncoding(new long[] { -1L, 0, 0, -1L }, 1, 2);
        assertAutomaticLongEncoding(new long[] { Long.MIN_VALUE, Long.MAX_VALUE, -1L, 0L }, 0, 4);
        for (int high = 0; high < Long.SIZE; high++)
        {
            for (int low = 0; low <= high; low++)
            {
                long mask = (1L << high) | (1L << low);
                long[] values = { -1L, 0, mask, 1L << high, 1L << low, mask, -1L };
                assertAutomaticLongEncoding(values, 1, values.length - 2);
            }
        }
        Random random = new Random(SEED);
        int[] lengths = { 1, 2, 7, 8, 9, 31, 64, 127, 257 };
        for (int length : lengths)
        {
            for (int shift = 0; shift < Long.SIZE; shift++)
            {
                long[] values = new long[length + 2];
                values[0] = values[length + 1] = -1L;
                for (int i = 1; i <= length; i++)
                    values[i] = random.nextLong() << shift;
                assertAutomaticLongEncoding(values, 1, length);
            }
        }
    }

    @Test
    public void testIntBytesReadAsUnsignedLong()
    {
        int[][] cases = { {}, { 0 }, { -1 }, { Integer.MIN_VALUE },
                        { 0, 1, -1, Integer.MIN_VALUE, Integer.MAX_VALUE } };
        for (int[] values : cases)
        {
            ArrayLongCompressed reader = new ArrayLongCompressed(new ArrayIntCompressed(values).toByteArray());
            for (int i = 0; i < values.length; i++)
                assertEquals(values[i] & 0xffffffffL, reader.get(i));
        }
    }

    private static void assertAutomaticLongEncoding(long[] source, int offset, int length)
    {
        long mask = 0;
        for (int i = 0; i < length; i++)
            mask |= source[offset + i];
        // Derive the header and payload bit by bit, independently of the encoder.
        int high = -1;
        int low = 0;
        for (int bit = 0; bit < Long.SIZE; bit++)
            if ((mask & (1L << bit)) != 0)
                high = bit;
        if (high >= 0)
            while (low < 31 && (mask & (1L << low)) == 0)
                low++;
        int width = high < 0 ? 0 : high - low + 1;
        byte[] expected = new byte[2 + Math.max(1, (width * length + 7) / 8)];
        expected[0] = (byte) width;
        expected[1] = (byte) low;
        for (int i = 0; i < length; i++)
        {
            for (int bit = 0; bit < width; bit++)
            {
                int pos = i * width + bit;
                if ((source[offset + i] & (1L << (low + width - 1 - bit))) != 0)
                    expected[2 + pos / 8] |= 1 << (7 - pos % 8);
            }
        }
        ArrayLongCompressed array = new ArrayLongCompressed(source, offset, length);
        Assert.assertArrayEquals("Expected automatic width and packed bytes", expected, array.toByteArray());
        ArrayLongCompressed oracleReader = new ArrayLongCompressed(expected);
        ArrayIntCompressed intReader = new ArrayIntCompressed(array.toByteArray());
        for (int i = 0; i < length; i++)
        {
            assertEquals(source[offset + i], array.get(i));
            assertEquals(source[offset + i], oracleReader.get(i));
            assertEquals((int) source[offset + i], intReader.get(i));
        }
        // Check that overwriting an entry preserves its neighbors, including on zero-width pages.
        for (int i = 0; i < length; i++)
        {
            array.set(i, 0);
            for (int j = 0; j < length; j++)
                assertEquals(i == j ? 0 : source[offset + j], array.get(j));
            array.set(i, source[offset + i]);
        }
        Assert.assertArrayEquals(expected, array.toByteArray());
    }
}
