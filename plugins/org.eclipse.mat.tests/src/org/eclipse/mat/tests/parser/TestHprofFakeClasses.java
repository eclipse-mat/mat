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

import static org.junit.Assert.assertEquals;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import org.eclipse.mat.hprof.HprofParserHandlerImpl;
import org.eclipse.mat.parser.index.IndexWriter.Identifier;
import org.eclipse.mat.parser.model.ClassImpl;
import org.eclipse.mat.snapshot.model.FieldDescriptor;
import org.junit.Test;

public class TestHprofFakeClasses {
    private static class CountingIdentifier extends Identifier {
        private int sortCount;

        @Override
        public void sort() {
            ++sortCount;
            super.sort();
        }
    }

    private static void checkAddresses(boolean missingClassLoader) throws Exception {
        HprofParserHandlerImpl handler = new HprofParserHandlerImpl();
        CountingIdentifier addresses = new CountingIdentifier();
        Field identifiers = HprofParserHandlerImpl.class.getDeclaredField("identifiers0"); //$NON-NLS-1$
        identifiers.setAccessible(true);
        identifiers.set(handler, addresses);
        Field alignment = HprofParserHandlerImpl.class.getDeclaredField("objectAlign"); //$NON-NLS-1$
        alignment.setAccessible(true);
        alignment.setInt(handler, 8);
        handler.addClass(new ClassImpl(64, ClassImpl.JAVA_LANG_CLASS, 0, 0,
                        new org.eclipse.mat.snapshot.model.Field[0], new FieldDescriptor[0]), -1, 8, 0);
        if (!missingClassLoader) {
            handler.addClass(new ClassImpl(32, ClassImpl.JAVA_LANG_CLASSLOADER, 0, 0,
                            new org.eclipse.mat.snapshot.model.Field[0], new FieldDescriptor[0]), -1, 8, 0);
        }
        addresses.add(0);
        addresses.sort();

        Method create = HprofParserHandlerImpl.class.getDeclaredMethod("createRequiredFakeClasses"); //$NON-NLS-1$
        create.setAccessible(true);
        create.invoke(handler);

        long classLoaderAddress = missingClassLoader ? 8 : 32;
        assertEquals(missingClassLoader ? 2 : 1, addresses.sortCount);
        assertEquals(3, addresses.size());
        assertEquals(0, addresses.get(0));
        assertEquals(classLoaderAddress, addresses.get(1));
        assertEquals(1, addresses.reverse(classLoaderAddress));
        assertEquals(2, addresses.reverse(64));
        assertEquals(ClassImpl.JAVA_LANG_CLASSLOADER, handler.lookupClass(classLoaderAddress).getName());
    }

    @Test
    public void testSkipsSecondSortCallWithoutNewClasses() throws Exception {
        checkAddresses(false);
    }

    @Test
    public void testResortsAfterAddingClass() throws Exception {
        checkAddresses(true);
    }
}
