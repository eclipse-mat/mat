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

import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.Random;

import org.eclipse.mat.parser.io.BitInputStream;
import org.eclipse.mat.parser.io.BitOutputStream;
import org.junit.Assert;
import org.junit.Test;

public class TestBitStreams
{
    /**
     * Reference bit encoder, independent of the stream implementation:
     * writes each value MSB first, one bit at a time, and zero pads the
     * final byte.
     */
    static byte[] bitStreamOracle(int[] values, int[] widths)
    {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int current = 0;
        int fill = 0;
        for (int i = 0; i < values.length; i++)
        {
            for (int bit = widths[i] - 1; bit >= 0; bit--)
            {
                current = (current << 1) | ((values[i] >>> bit) & 1);
                if (++fill == 8)
                {
                    bytes.write(current);
                    current = 0;
                    fill = 0;
                }
            }
        }
        if (fill != 0)
            bytes.write(current << (8 - fill));
        return bytes.toByteArray();
    }

    @Test
    public void testBitStreamEncoding() throws IOException
    {
        Random random = new Random(6);
        int[] values = new int[50000];
        int[] widths = new int[values.length];
        int count = 0;
        int bitOffset = 0;
        for (int width = 0; width <= 32; width++)
        {
            for (int offset = 0; offset < 8; offset++)
            {
                // Pad to a byte boundary, then start at each bit offset within a byte.
                widths[count++] = (8 - bitOffset) & 7;
                widths[count++] = offset;
                for (int value : new int[] { 0, -1, Integer.MIN_VALUE, random.nextInt() })
                {
                    values[count] = value;
                    widths[count++] = width;
                }
                bitOffset = (offset + 4 * width) & 7;
            }
        }
        for (; count < values.length; count++)
        {
            values[count] = random.nextInt();
            widths[count] = random.nextInt(33);
        }
        byte[] expected = bitStreamOracle(values, widths);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (BitOutputStream out = new BitOutputStream(bytes))
        {
            for (int i = 0; i < values.length; i++)
            {
                int written = widths[i] == 1 ? out.writeBit(values[i] & 1) : out.writeInt(values[i], widths[i]);
                Assert.assertEquals(widths[i], written);
            }
        }
        Assert.assertArrayEquals(expected, bytes.toByteArray());
        for (int tail = 0; tail < 8; tail++)
        {
            ByteArrayOutputStream padded = new ByteArrayOutputStream();
            try (BitOutputStream out = new BitOutputStream(padded))
            {
                out.writeInt(-1, tail);
            }
            byte[] expectedPadding = tail == 0 ? new byte[0] : new byte[] { (byte) (0xff << (8 - tail)) };
            Assert.assertArrayEquals(expectedPadding, padded.toByteArray());
        }
        // Short reads also cover buffer boundaries; 32-bit fields must keep the sign bit.
        for (final int chunk : new int[] { BitInputStream.DEFAULT_BUFFER_SIZE,
                        BitInputStream.DEFAULT_BUFFER_SIZE - 1, 1, 2, 3, 4, 5, 7 })
            checkReads(expected, values, widths, chunk, "encoding");
    }

    @Test
    public void testBufferBoundaries() throws IOException
    {
        Assert.assertEquals(BitOutputStream.DEFAULT_BUFFER_SIZE, BitInputStream.DEFAULT_BUFFER_SIZE);
        for (int delta = -5; delta <= 5; delta++)
        {
            int prefixBytes = BitOutputStream.DEFAULT_BUFFER_SIZE + delta;
            int prefixFields = (prefixBytes + 3) / 4;
            for (int offset = 0; offset < 8; offset++)
            {
                for (int width = 0; width <= 32; width++)
                {
                    for (int direction : new int[] { 1, -1 })
                    {
                        int[] values = new int[prefixFields + 35];
                        int[] widths = new int[values.length];
                        Arrays.fill(widths, 0, prefixFields, 32);
                        widths[prefixFields - 1] = ((prefixBytes - 1) % 4 + 1) * 8;
                        for (int i = 0; i < values.length; i++)
                            values[i] = 0x9e3779b9 * (i + 1);
                        widths[prefixFields] = offset;
                        // Start each width at the selected boundary offset, then cross the boundary
                        // with subsequent widths in both ascending and descending order.
                        for (int i = 0; i <= 32; i++)
                            widths[prefixFields + 1 + i] = Math.floorMod(width + direction * i, 33);
                        widths[values.length - 1] = 32;
                        byte[] expected = bitStreamOracle(values, widths);
                        String context = "delta=" + delta + ", offset=" + offset + ", width=" + width
                                        + ", direction=" + direction;
                        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                        try (BitOutputStream out = new BitOutputStream(bytes))
                        {
                            for (int i = 0; i < values.length; i++)
                            {
                                if (widths[i] == 1)
                                    out.writeBit(values[i] & 1);
                                else
                                    out.writeInt(values[i], widths[i]);
                            }
                        }
                        Assert.assertArrayEquals(context, expected, bytes.toByteArray());
                        // Use full-buffer and sub-four-byte refills to exercise prefetch
                        // and byte-wise fallback, respectively.
                        for (int chunk : new int[] { BitInputStream.DEFAULT_BUFFER_SIZE, 1, 2, 3 })
                            checkReads(expected, values, widths, chunk, context);
                    }
                }
            }
        }
    }

    private static void checkReads(byte[] expected, int[] values, int[] widths, final int chunk, String context)
                    throws IOException
    {
        InputStream shortReads = new ByteArrayInputStream(expected)
        {
            @Override
            public synchronized int read(byte[] b, int off, int len)
            {
                return super.read(b, off, Math.min(len, chunk));
            }
        };
        try (BitInputStream in = new BitInputStream(shortReads))
        {
            long bits = 0;
            for (int i = 0; i < values.length; i++)
            {
                int actual = widths[i] == 1 ? in.readBit() : in.readInt(widths[i]);
                Assert.assertEquals(context, (int) (values[i] & ((1L << widths[i]) - 1)), actual);
                bits += widths[i];
            }
            Assert.assertEquals(context, 0, in.readInt((int) ((8 - (bits & 7)) & 7)));
            try
            {
                in.readBit();
                Assert.fail(context + ": Expected EOFException after end of stream");
            }
            catch (EOFException expectedEOF)
            {}
            Assert.assertEquals(0, in.readInt(0));
        }
    }

    @Test
    public void testFlushAfterIntPrefetch() throws IOException
    {
        byte[] data = new byte[BitInputStream.DEFAULT_BUFFER_SIZE + 4];
        Arrays.fill(data, 0, BitInputStream.DEFAULT_BUFFER_SIZE, (byte) 0xff);
        data[BitInputStream.DEFAULT_BUFFER_SIZE] = (byte) 0x80;
        try (BitInputStream in = new BitInputStream(new ByteArrayInputStream(data)))
        {
            Assert.assertEquals(0xff, in.readInt(8));
            Assert.assertEquals(1, in.readBit());
            // Discard the remaining bits from the four-byte prefetch and the entire input buffer.
            in.flush();
            Assert.assertEquals(Integer.MIN_VALUE, in.readInt(32));
            Assert.assertThrows(EOFException.class, in::readBit);
        }
    }

    @Test
    public void testArgumentAssertions() throws IOException
    {
        // Preserve existing behavior with assertions disabled; when enabled, verify that
        // invalid arguments are rejected before accessing the streams.
        if (!BitInputStream.class.desiredAssertionStatus() || !BitOutputStream.class.desiredAssertionStatus())
            return;
        try (BitInputStream in = new BitInputStream(new ByteArrayInputStream(new byte[0]));
                        BitOutputStream out = new BitOutputStream(new ByteArrayOutputStream()))
        {
            for (int width : new int[] { -1, 33, Integer.MIN_VALUE, Integer.MAX_VALUE })
            {
                Assert.assertThrows(AssertionError.class, () -> in.readInt(width));
                Assert.assertThrows(AssertionError.class, () -> out.writeInt(0, width));
            }
            for (int bit : new int[] { -1, 2, Integer.MIN_VALUE, Integer.MAX_VALUE })
                Assert.assertThrows(AssertionError.class, () -> out.writeBit(bit));
            Assert.assertEquals(0, in.readInt(0));
            Assert.assertEquals(0, out.writeInt(-1, 0));
        }
    }

    @Test
    public void testEarlyDrainFailure() throws IOException
    {
        final IOException failure = new IOException("Buffer write failure");
        BitOutputStream out = new BitOutputStream(new OutputStream()
        {
            @Override
            public void write(int b) throws IOException
            {
                throw failure;
            }
        });
        for (int i = 0; i < BitOutputStream.DEFAULT_BUFFER_SIZE - 1; i++)
            out.writeInt(i, 8);
        Assert.assertSame(failure, Assert.assertThrows(IOException.class, () -> out.writeInt(-1, 32)));
        Assert.assertSame(failure, Assert.assertThrows(IOException.class, out::close));
    }

    @Test
    public void testBitStreamFlushAndFailures() throws IOException
    {
        final boolean[] closed = new boolean[1];
        ByteArrayOutputStream bytes = new ByteArrayOutputStream()
        {
            @Override
            public void close()
            {
                closed[0] = true;
            }
        };
        try (BitOutputStream out = new BitOutputStream(bytes))
        {
            out.flush();
            out.writeBit(1);
            out.flush();
            out.flush();
            out.writeInt(0xabc, 12);
            out.flush();
            out.writeInt(-1, 0);
            out.writeBit(0);
        }
        assertTrue(closed[0]);
        Assert.assertArrayEquals(new byte[] { (byte) 0x80, (byte) 0xab, (byte) 0xc0, 0 }, bytes.toByteArray());
        InputStream shortReads = new ByteArrayInputStream(new byte[] { (byte) 0xa0, 0, 0, (byte) 0xd0 })
        {
            @Override
            public synchronized int read(byte[] b, int off, int len)
            {
                return super.read(b, off, Math.min(len, 3));
            }
        };
        try (BitInputStream in = new BitInputStream(shortReads))
        {
            Assert.assertEquals(10, in.readInt(4));
            // flush discards the whole read-ahead buffer and pending bits, it is not just byte alignment.
            in.flush();
            Assert.assertEquals(0xd0, in.readInt(8));
        }
        for (int length = 0; length < 4; length++)
        {
            try (BitInputStream in = new BitInputStream(new ByteArrayInputStream(new byte[length])))
            {
                try
                {
                    in.readInt(32);
                    Assert.fail("Expected EOFException for a truncated field");
                }
                catch (EOFException expectedEOF)
                {}
            }
        }
        final IOException failure = new IOException("bit stream I/O failure test");
        BitInputStream brokenIn = new BitInputStream(new InputStream()
        {
            @Override
            public int read() throws IOException
            {
                throw failure;
            }
        });
        try (BitInputStream in = brokenIn)
        {
            Assert.assertEquals(0, in.readInt(0));
            try
            {
                in.readBit();
                Assert.fail("Read exception should not be swallowed");
            }
            catch (IOException actual)
            {
                Assert.assertSame(failure, actual);
            }
        }
        BitInputStream brokenClose = new BitInputStream(new ByteArrayInputStream(new byte[0])
        {
            @Override
            public void close() throws IOException
            {
                throw failure;
            }
        });
        try
        {
            brokenClose.close();
            Assert.fail("Input stream close exception should not be swallowed");
        }
        catch (IOException actual)
        {
            Assert.assertSame(failure, actual);
        }
        for (int operation = 0; operation < 3; operation++)
        {
            final int failingOperation = operation;
            BitOutputStream out = new BitOutputStream(new OutputStream()
            {
                @Override
                public void write(int b) throws IOException
                {
                    if (failingOperation == 0)
                        throw failure;
                }
                @Override
                public void flush() throws IOException
                {
                    if (failingOperation == 1)
                        throw failure;
                }
                @Override
                public void close() throws IOException
                {
                    if (failingOperation == 2)
                        throw failure;
                }
            });
            out.writeBit(1);
            try
            {
                out.close();
                Assert.fail("Write, flush or close exception should not be swallowed");
            }
            catch (IOException actual)
            {
                Assert.assertSame(failure, actual);
            }
        }
    }
}
