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

import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.file.Files;

import org.eclipse.mat.hprof.HprofParserHandlerImpl;
import org.eclipse.mat.parser.index.IIndexReader.IOne2SizeIndex;
import org.eclipse.mat.parser.index.IndexWriter.IntIndexStreamer;
import org.eclipse.mat.parser.index.IndexWriter.SizeIndexCollectorUncompressed;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class TestHprofArraySizes {
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void testArraySizeIndexEncoding() throws Exception {
        Class<?> type = Class.forName(HprofParserHandlerImpl.class.getName() + "$ObjectToSize", false, //$NON-NLS-1$
                        HprofParserHandlerImpl.class.getClassLoader());
        Constructor<?> constructor = type.getDeclaredConstructor(int.class);
        constructor.setAccessible(true);
        Method set = type.getDeclaredMethod("set", int.class, long.class); //$NON-NLS-1$
        set.setAccessible(true);
        Method write = type.getDeclaredMethod("writeTo", File.class); //$NON-NLS-1$
        write.setAccessible(true);

        long[] expected = { 0, 24, 2032, 2040, 2048, 25, 4096, 0x80000000L, 0 };
        Object sizes = constructor.newInstance(expected.length);
        for (int i = 1; i < expected.length - 1; i++) {
            set.invoke(sizes, i, expected[i]);
        }
        // A recorded sparse value still takes precedence over a later inline value.
        set.invoke(sizes, 6, 32L);

        File actual = folder.newFile("actual.index"); //$NON-NLS-1$
        IOne2SizeIndex reader = (IOne2SizeIndex) write.invoke(sizes, actual);
        try {
            assertEquals(expected.length, reader.size());
            for (int i = 0; i < expected.length; i++) {
                assertEquals("size at " + i, expected[i], reader.getSize(i)); //$NON-NLS-1$
            }
        } finally {
            reader.close();
        }

        File reference = folder.newFile("reference.index"); //$NON-NLS-1$
        int[] encoded = new int[expected.length];
        for (int i = 0; i < expected.length; i++) {
            encoded[i] = SizeIndexCollectorUncompressed.compress(expected[i]);
        }
        new IntIndexStreamer().writeTo(reference, encoded).close();
        assertArrayEquals(Files.readAllBytes(reference.toPath()), Files.readAllBytes(actual.toPath()));
    }
}
