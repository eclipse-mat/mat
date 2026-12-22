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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;

import org.eclipse.mat.collect.HashMapLongObject;
import org.eclipse.mat.hprof.HprofParserHandlerImpl;
import org.eclipse.mat.hprof.IHprofParserHandler.HeapObject;
import org.eclipse.mat.parser.model.ClassImpl;
import org.eclipse.mat.snapshot.model.Field;
import org.eclipse.mat.snapshot.model.FieldDescriptor;
import org.eclipse.mat.snapshot.model.IObject;
import org.eclipse.mat.snapshot.model.IPrimitiveArray;
import org.eclipse.mat.snapshot.model.ObjectReference;
import org.junit.Test;

public class TestHprofPrimitiveFields {
    private static final int[] ID_SIZES = { 4, 8 };
    private static final long CHILD_ADDRESS = 100;
    private static final long PARENT_ADDRESS = 101;
    private static final long INSTANCE_ADDRESS = 500;
    private static final long FILE_POSITION = 42;
    private static final long INSTANCE_SIZE = 64;
    private static final int[] NO_FIELDS = {};
    private static final int[] CHILD = { IObject.Type.BOOLEAN, IObject.Type.OBJECT, IObject.Type.CHAR,
                    IObject.Type.FLOAT, IObject.Type.DOUBLE, IObject.Type.BYTE, IObject.Type.OBJECT,
                    IObject.Type.SHORT, IObject.Type.INT, IObject.Type.LONG };
    private static final int[] PARENT = { IObject.Type.OBJECT, IObject.Type.LONG, IObject.Type.INT };
    private static final long WIDE_VALUE = 0x123456789abcdefL;

    @Test
    public void testMixedFieldsAndInheritance() throws Exception {
        for (int idSize : ID_SIZES) {
            byte[] bytes = data(idSize, CHILD, PARENT);
            HeapObject object = prepare(idSize, CHILD, PARENT, bytes, false);
            assertArrayEquals(new long[] { CHILD_ADDRESS, reference(idSize), reference(idSize) },
                            object.references.toArray());
            assertEquals(INSTANCE_SIZE, object.usedHeapSize);
            assertEquals(CHILD_ADDRESS, object.clazz.getObjectAddress());
            assertSame(bytes, object.instanceData);
            assertEquals(FILE_POSITION, object.filePosition);

            // Preserve the existing handling of extra trailing bytes.
            HeapObject tail = prepare(idSize, CHILD, PARENT, Arrays.copyOf(bytes, bytes.length + 3), false);
            assertArrayEquals(object.references.toArray(), tail.references.toArray());
        }
    }

    @Test
    public void testEmptyFields() throws Exception {
        for (int idSize : ID_SIZES) {
            HeapObject object = prepare(idSize, NO_FIELDS, NO_FIELDS, new byte[0], false);
            assertArrayEquals(new long[] { CHILD_ADDRESS }, object.references.toArray());
            assertEquals(INSTANCE_SIZE, object.usedHeapSize);
        }
    }

    @Test
    public void testClassInstancePseudoStatics() throws Exception {
        for (int idSize : ID_SIZES) {
            HeapObject object = prepare(idSize, CHILD, PARENT, data(idSize, CHILD, PARENT), true);
            assertArrayEquals(new long[] { CHILD_ADDRESS, 0, reference(idSize), reference(idSize) },
                            object.references.toArray());
        }
    }

    @Test
    public void testTruncatedPrimitiveFields() throws Exception {
        for (int idSize : ID_SIZES) {
            for (int type = IObject.Type.BOOLEAN; type <= IObject.Type.LONG; type++) {
                int[] layout = { type };
                byte[] bytes = data(idSize, layout);
                assertEquals(IPrimitiveArray.ELEMENT_SIZE[type], bytes.length);
                for (int length = 0; length < bytes.length; length++) {
                    byte[] truncated = Arrays.copyOf(bytes, length);
                    assertThrows("Truncated primitive field " + type + "/" + length, EOFException.class,
                                    () -> prepare(idSize, layout, NO_FIELDS, truncated, false)); //$NON-NLS-1$ //$NON-NLS-2$
                }
            }
        }
    }

    @Test
    public void testInvalidTypesRetainDecodeFailure() throws Exception {
        for (int idSize : ID_SIZES) {
            for (int type : new int[] { 0, 1, 3, 12, 255 }) {
                int[] layout = { type };
                IOException error = assertThrows(IOException.class,
                                () -> prepare(idSize, layout, NO_FIELDS, new byte[8], false));
                assertEquals(IOException.class, error.getClass());
                assertNotNull(error.getMessage());
            }
        }
    }

    private static HeapObject prepare(int idSize, int[] childTypes, int[] parentTypes, byte[] bytes,
                    boolean classObject) throws Exception {
        HprofParserHandlerImpl handler = new HprofParserHandlerImpl();
        // Exercise pass-2 field traversal without writing heap dump indexes.
        java.lang.reflect.Field classMap = HprofParserHandlerImpl.class.getDeclaredField("classesByAddress"); //$NON-NLS-1$
        classMap.setAccessible(true);
        @SuppressWarnings("unchecked")
        HashMapLongObject<ClassImpl> classes = (HashMapLongObject<ClassImpl>) classMap.get(handler);
        FieldDescriptor[] child = descriptors("child", childTypes); //$NON-NLS-1$
        FieldDescriptor[] parent = descriptors("parent", parentTypes); //$NON-NLS-1$
        ClassImpl childClass = new ClassImpl(CHILD_ADDRESS, "test.Child", PARENT_ADDRESS, 0, new Field[0], child); //$NON-NLS-1$
        childClass.setHeapSizePerInstance(INSTANCE_SIZE);
        classes.put(CHILD_ADDRESS, childClass);
        classes.put(PARENT_ADDRESS, new ClassImpl(PARENT_ADDRESS, "test.Parent", 0, 0, new Field[0], parent)); //$NON-NLS-1$

        ClassImpl instanceClass = null;
        if (classObject) {
            Field[] statics = new Field[child.length + parent.length];
            for (int i = 0; i < statics.length; i++) {
                FieldDescriptor field = i < child.length ? child[i] : parent[i - child.length];
                statics[i] = new Field("<" + field.getName() + ">", field.getType(), null); //$NON-NLS-1$ //$NON-NLS-2$
            }
            instanceClass = new ClassImpl(INSTANCE_ADDRESS, "test.ClassObject", 0, 0, statics, new FieldDescriptor[0]); //$NON-NLS-1$
            instanceClass.setClassInstance(childClass);
            classes.put(INSTANCE_ADDRESS, instanceClass);
        }

        HeapObject object = HeapObject.forInstance(INSTANCE_ADDRESS, CHILD_ADDRESS, bytes, FILE_POSITION, idSize);
        Method prepare = HprofParserHandlerImpl.class.getDeclaredMethod("prepareHeapObject", HeapObject.class); //$NON-NLS-1$
        prepare.setAccessible(true);
        try {
            prepare.invoke(handler, object);
        } catch (InvocationTargetException e) {
            // Expose parser failures directly to the exception assertions.
            if (e.getCause() instanceof IOException cause) {
                throw cause;
            }
            throw e;
        }
        if (instanceClass != null) {
            assertPseudoStatics(instanceClass, idSize);
        }
        return object;
    }

    private static FieldDescriptor[] descriptors(String prefix, int[] types) {
        FieldDescriptor[] result = new FieldDescriptor[types.length];
        for (int i = 0; i < types.length; i++) {
            result[i] = new FieldDescriptor(prefix + i, types[i]);
        }
        return result;
    }

    private static long reference(int idSize) {
        return idSize == 4 ? 0xf0000001L : 0x1234567800000001L;
    }

    private static byte[] data(int idSize, int[]... layouts) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            int referenceIndex = 0;
            for (int[] layout : layouts) {
                for (int type : layout) {
                    switch (type) {
                        case IObject.Type.OBJECT -> {
                            long address = referenceIndex++ == 1 ? 0 : reference(idSize);
                            if (idSize == 4) {
                                out.writeInt((int) address);
                            } else {
                                out.writeLong(address);
                            }
                        }
                        case IObject.Type.BOOLEAN -> out.writeBoolean(true);
                        case IObject.Type.CHAR -> out.writeChar('\ufffe');
                        case IObject.Type.FLOAT -> out.writeFloat(1.25f);
                        case IObject.Type.DOUBLE -> out.writeDouble(-2.5d);
                        case IObject.Type.BYTE -> out.writeByte(-7);
                        case IObject.Type.SHORT -> out.writeShort(-1234);
                        case IObject.Type.INT -> out.writeInt(0x89abcdef);
                        case IObject.Type.LONG -> out.writeLong(WIDE_VALUE);
                        default -> throw new IllegalArgumentException();
                    }
                }
            }
        }
        return bytes.toByteArray();
    }

    private static void assertPseudoStatics(ClassImpl clazz, int idSize) {
        Object[] expected = { true, reference(idSize), '\ufffe', 1.25f, -2.5d, (byte) -7, null,
                        (short) -1234, 0x89abcdef, WIDE_VALUE, reference(idSize), WIDE_VALUE, 0x89abcdef };
        assertEquals(expected.length, clazz.getStaticFields().size());
        for (int i = 0; i < expected.length; i++) {
            Object value = clazz.getStaticFields().get(i).getValue();
            if (value instanceof ObjectReference reference) {
                value = reference.getObjectAddress();
            }
            assertEquals("Pseudo-static field " + i, expected[i], value); //$NON-NLS-1$
        }
    }
}
