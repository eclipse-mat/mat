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
 *    Yi Yang (Alibaba) - batched bit writes for performance
 *******************************************************************************/
package org.eclipse.mat.parser.io;

import java.io.Closeable;
import java.io.Flushable;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public class BitOutputStream implements Flushable, Closeable
{

    public final static int DEFAULT_BUFFER_SIZE = 16 * 1024;

    private OutputStream os;
    private long current;
    private ByteBuffer buffer;
    private int fill;

    public BitOutputStream(final OutputStream os)
    {
        this.os = os;
        this.buffer = ByteBuffer.allocate(DEFAULT_BUFFER_SIZE).order(ByteOrder.BIG_ENDIAN);
    }

    public void flush() throws IOException
    {
        if (fill != 0)
        {
            write((int) (current << (8 - fill)));
            fill = 0;
            current = 0;
        }

        os.write(buffer.array(), 0, buffer.position());
        buffer.clear();

        os.flush();
    }

    public void close() throws IOException
    {
        flush();
        os.close();
        os = null;
        buffer = null;
    }

    private void write(final int b) throws IOException
    {
        if (!buffer.hasRemaining())
        {
            os.write(buffer.array());
            buffer.clear();
        }
        buffer.put((byte) b);
    }

    public int writeBit(final int bit) throws IOException
    {
        assert bit == 0 || bit == 1;
        return writeInt(bit, 1);
    }

    public int writeInt(int x, final int len) throws IOException
    {
        assert len >= 0 && len <= 32;
        // At most 7 pending bits plus 32 new bits fit in a long, so there is
        // no need to split the value across bytes via a temporary array.
        current = (current << len) | (x & ((1L << len) - 1));
        int remaining = fill + len;
        if ((remaining >>> 3) > buffer.remaining())
        {
            os.write(buffer.array(), 0, buffer.position());
            buffer.clear();
        }
        // Capacity is sufficient; write four complete bytes in one big-endian operation.
        if (remaining >= 32)
        {
            remaining -= 32;
            buffer.putInt((int) (current >>> remaining));
        }
        else
        {
            while (remaining >= 8)
            {
                remaining -= 8;
                buffer.put((byte) (current >>> remaining));
            }
        }
        fill = remaining;
        return len;
    }

}
