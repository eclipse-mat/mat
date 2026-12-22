/*******************************************************************************
 * Copyright (c) 2026 Netflix, Inc.
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *    Netflix - initial implementation
 *******************************************************************************/
package org.eclipse.mat.tests.parser;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.util.Arrays;

import org.eclipse.mat.hprof.ByteArrayPositionInputStream;
import org.junit.Test;

public class TestByteArrayPositionInputStream
{
    private static final byte[] EIGHT_BYTES = new byte[] { 0x01, 0x23, 0x45, 0x67, (byte) 0x89, (byte) 0xab,
                    (byte) 0xcd, (byte) 0xef };

    @Test
    public void testReadAllTypesSequentially() throws IOException
    {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(baos))
        {
            out.writeBoolean(true);
            out.writeBoolean(false);
            out.writeByte(-7);
            out.writeByte(0xfe);
            out.writeShort(-1234);
            out.writeShort(0xfedc);
            out.writeChar('\ufffe');
            out.writeInt(0x89abcdef);
            out.writeInt(0xdeadbeef);
            out.writeFloat(-1.25f);
            out.writeLong(0x0123456789abcdefL);
            out.writeDouble(-2.5d);
            out.writeInt(0xf0000001);
            out.writeLong(0x1234567800000001L);
            out.write(new byte[] { 10, 20, 30, 40 });
        }

        byte[] fixture = baos.toByteArray();
        try (ByteArrayPositionInputStream in = new ByteArrayPositionInputStream(fixture, 8))
        {
            assertEquals(0L, in.position());
            assertTrue(in.readBoolean());
            assertFalse(in.readBoolean());
            assertEquals((byte) -7, in.readByte());
            assertEquals(0xfe, in.readUnsignedByte());
            assertEquals((short) -1234, in.readShort());
            assertEquals(0xfedc, in.readUnsignedShort());
            assertEquals('\ufffe', in.readChar());
            assertEquals(0x89abcdef, in.readInt());
            assertEquals(0xdeadbeefL, in.readUnsignedInt());
            assertEquals(-1.25f, in.readFloat(), 0.0f);
            assertEquals(0x0123456789abcdefL, in.readLong());
            assertEquals(-2.5d, in.readDouble(), 0.0d);
            assertEquals(0xf0000001L, in.readID(4));
            assertEquals(0x1234567800000001L, in.readID(8));

            byte[] tail = new byte[4];
            in.readFully(tail);
            assertArrayEquals(new byte[] { 10, 20, 30, 40 }, tail);
            assertEquals(fixture.length, in.position());
            assertEquals(-1, in.read());
        }
    }

    @Test
    public void testTruncatedFixedWidthTypesThrowEOF() throws IOException
    {
        // 1-byte reads on empty input
        assertThrows(EOFException.class, () -> new ByteArrayPositionInputStream(new byte[0], 8).readBoolean());
        assertThrows(EOFException.class, () -> new ByteArrayPositionInputStream(new byte[0], 8).readByte());
        assertThrows(EOFException.class, () -> new ByteArrayPositionInputStream(new byte[0], 8).readUnsignedByte());

        // 2-byte reads on 0..1 bytes
        for (int len = 0; len < 2; len++)
        {
            byte[] buf = Arrays.copyOf(EIGHT_BYTES, len);
            assertThrows(EOFException.class, () -> new ByteArrayPositionInputStream(buf, 8).readShort());
            assertThrows(EOFException.class, () -> new ByteArrayPositionInputStream(buf, 8).readUnsignedShort());
            assertThrows(EOFException.class, () -> new ByteArrayPositionInputStream(buf, 8).readChar());
        }

        // 4-byte reads on 0..3 bytes
        for (int len = 0; len < 4; len++)
        {
            byte[] buf = Arrays.copyOf(EIGHT_BYTES, len);
            assertThrows(EOFException.class, () -> new ByteArrayPositionInputStream(buf, 4).readInt());
            assertThrows(EOFException.class, () -> new ByteArrayPositionInputStream(buf, 4).readUnsignedInt());
            assertThrows(EOFException.class, () -> new ByteArrayPositionInputStream(buf, 4).readFloat());
            assertThrows(EOFException.class, () -> new ByteArrayPositionInputStream(buf, 4).readID(4));
        }

        // 8-byte reads on 0..7 bytes
        for (int len = 0; len < 8; len++)
        {
            byte[] buf = Arrays.copyOf(EIGHT_BYTES, len);
            assertThrows(EOFException.class, () -> new ByteArrayPositionInputStream(buf, 8).readLong());
            assertThrows(EOFException.class, () -> new ByteArrayPositionInputStream(buf, 8).readDouble());
            assertThrows(EOFException.class, () -> new ByteArrayPositionInputStream(buf, 8).readID(8));
        }
    }

    @Test
    public void testTruncatedReadLongAtNonZeroOffsetThrowsEOF() throws IOException
    {
        byte[] buf = new byte[12];
        for (int remaining = 0; remaining < 8; remaining++)
        {
            try (ByteArrayPositionInputStream in = new ByteArrayPositionInputStream(buf, 8))
            {
                in.seek(buf.length - remaining);
                assertThrows(EOFException.class, in::readLong);
                assertThrows(EOFException.class, in::readDouble);
                assertThrows(EOFException.class, () -> in.readID(8));
            }
        }
    }

    @Test
    public void testSkipBytesAndReadFullyTruncation() throws IOException
    {
        try (ByteArrayPositionInputStream in = new ByteArrayPositionInputStream(EIGHT_BYTES, 8))
        {
            assertEquals(3, in.skipBytes(3));
            assertEquals(3L, in.position());
            assertEquals(5, in.skipBytes(10));
            assertEquals(8L, in.position());
            assertEquals(0, in.skipBytes(1));

            in.seek(5);
            assertThrows(EOFException.class, () -> in.readFully(new byte[4]));
        }
    }
}
