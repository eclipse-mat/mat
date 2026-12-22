/*******************************************************************************
 * Copyright (c) 2008, 2026 SAP AG and others.
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *    SAP AG - initial API and implementation
 *    Yi Yang (Alibaba) - batched bit reads for performance
 *******************************************************************************/
package org.eclipse.mat.parser.io;

import java.io.Closeable;
import java.io.EOFException;
import java.io.Flushable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public class BitInputStream implements Flushable, Closeable
{
    public final static int DEFAULT_BUFFER_SIZE = 16 * 1024;

    private InputStream is;
    private long current;
    private ByteBuffer buffer;
    private int fill;

    public BitInputStream(final InputStream is)
    {
        this.is = is;
        this.buffer = ByteBuffer.allocate(DEFAULT_BUFFER_SIZE).order(ByteOrder.BIG_ENDIAN);
        this.buffer.limit(0);
    }

    public void flush()
    {
        buffer.clear().limit(0);
        fill = 0;
        current = 0;
    }

    public void close() throws IOException
    {
        is.close();
        is = null;
        buffer = null;
    }

    private int read() throws IOException
    {
        if (!buffer.hasRemaining())
        {
            int available = is.read(buffer.array());
            if (available == -1)
                throw new EOFException();
            buffer.clear().limit(available);
        }

        return buffer.get() & 0xFF;
    }

    public int readBit() throws IOException
    {
        return readInt(1);
    }

    public int readInt(int len) throws IOException
    {
        assert len >= 0 && len <= 32;
        // Up to 31 leftover bits plus a 32-bit prefetch still fit in a long,
        // so most reads avoid the per-byte path.
        while (fill < len)
        {
            if (buffer.remaining() >= Integer.BYTES)
            {
                current = (current << 32) | (buffer.getInt() & 0xffffffffL);
                fill += 32;
            }
            else
            {
                current = (current << 8) | read();
                fill += 8;
            }
        }
        fill -= len;
        return (int) ((current >>> fill) & ((1L << len) - 1));
    }

}
