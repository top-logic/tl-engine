/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;

import junit.framework.TestCase;

/**
 * Finds the classes of a module that build the control of a {@link UIElement} directly with
 * {@link UIElement#createControl(ViewContext)} instead of through
 * {@link ViewContext#createControl(UIElement)}.
 *
 * <p>
 * A control built directly is not recorded in the {@link FocusTargets} of its view, so a
 * {@code <focus>} naming its element does nothing. The classes are searched in their compiled form:
 * every method reference to {@code createControl(ViewContext)} of a {@link UIElement} type counts,
 * except a call of an element to the implementation of a super class.
 * </p>
 */
public class ControlCreationCalls {

	private static final String METHOD_NAME = "createControl";

	private static final String DESCRIPTOR_PREFIX =
		"(L" + ViewContext.class.getName().replace('.', '/') + ";)";

	private static final int CONSTANT_UTF8 = 1;

	private static final int CONSTANT_INTEGER = 3;

	private static final int CONSTANT_FLOAT = 4;

	private static final int CONSTANT_LONG = 5;

	private static final int CONSTANT_DOUBLE = 6;

	private static final int CONSTANT_CLASS = 7;

	private static final int CONSTANT_METHODREF = 10;

	private static final int CONSTANT_INTERFACE_METHODREF = 11;

	private static final int CONSTANT_NAME_AND_TYPE = 12;

	private static final int CONSTANT_METHOD_HANDLE = 15;

	/**
	 * Fails if a class compiled into the directory the given class was loaded from builds the
	 * control of an element directly.
	 *
	 * @param moduleClass
	 *        A class of the module to check, loaded from the module's class directory.
	 */
	public static void assertNoDirectCalls(Class<?> moduleClass) throws IOException {
		File classes = classesDirOf(moduleClass);
		List<String> calls = directCalls(classes);
		TestCase.assertTrue("Controls of elements must be built with ViewContext.createControl(UIElement), "
			+ "so that a <focus> reaches them. Direct calls of UIElement.createControl(ViewContext): " + calls,
			calls.isEmpty());
	}

	/**
	 * The directory the given class was loaded from.
	 */
	public static File classesDirOf(Class<?> moduleClass) {
		try {
			File location = new File(moduleClass.getProtectionDomain().getCodeSource().getLocation().toURI());
			TestCase.assertTrue("Classes must be loaded from a directory: " + location, location.isDirectory());
			return location;
		} catch (URISyntaxException ex) {
			throw new IllegalStateException(ex);
		}
	}

	/**
	 * The direct calls of {@link UIElement#createControl(ViewContext)} in the classes below the given
	 * directory, each described as {@code caller -> element type}.
	 */
	public static List<String> directCalls(File classesDir) throws IOException {
		List<String> result = new ArrayList<>();
		collect(classesDir, result);
		return result;
	}

	private static void collect(File file, List<String> result) throws IOException {
		if (file.isDirectory()) {
			File[] children = file.listFiles();
			if (children != null) {
				for (File child : children) {
					collect(child, result);
				}
			}
		} else if (file.getName().endsWith(".class")) {
			try (InputStream in = new FileInputStream(file)) {
				checkClass(new DataInputStream(in), result);
			}
		}
	}

	private static void checkClass(DataInputStream in, List<String> result) throws IOException {
		in.readInt(); // magic
		in.readUnsignedShort(); // minor
		in.readUnsignedShort(); // major
		int count = in.readUnsignedShort();
		int[] tags = new int[count];
		String[] utf8 = new String[count];
		int[] first = new int[count];
		int[] second = new int[count];
		for (int index = 1; index < count; index++) {
			int tag = in.readUnsignedByte();
			tags[index] = tag;
			switch (tag) {
				case CONSTANT_UTF8:
					utf8[index] = in.readUTF();
					break;
				case CONSTANT_INTEGER:
				case CONSTANT_FLOAT:
					in.readInt();
					break;
				case CONSTANT_LONG:
				case CONSTANT_DOUBLE:
					in.readLong();
					index++;
					break;
				case CONSTANT_METHOD_HANDLE:
					in.readUnsignedByte();
					in.readUnsignedShort();
					break;
				case CONSTANT_CLASS:
				case 8: // String
				case 16: // MethodType
				case 19: // Module
				case 20: // Package
					first[index] = in.readUnsignedShort();
					break;
				case 9: // Fieldref
				case CONSTANT_METHODREF:
				case CONSTANT_INTERFACE_METHODREF:
				case CONSTANT_NAME_AND_TYPE:
				case 17: // Dynamic
				case 18: // InvokeDynamic
					first[index] = in.readUnsignedShort();
					second[index] = in.readUnsignedShort();
					break;
				default:
					throw new IOException("Unknown constant pool tag " + tag + ".");
			}
		}
		in.readUnsignedShort(); // access flags
		int thisClass = in.readUnsignedShort();
		String caller = utf8[first[thisClass]].replace('/', '.');

		for (int index = 1; index < count; index++) {
			if (tags[index] != CONSTANT_METHODREF && tags[index] != CONSTANT_INTERFACE_METHODREF) {
				continue;
			}
			int nameAndType = second[index];
			String name = utf8[first[nameAndType]];
			String descriptor = utf8[second[nameAndType]];
			if (!METHOD_NAME.equals(name) || !descriptor.startsWith(DESCRIPTOR_PREFIX)) {
				continue;
			}
			String owner = utf8[first[first[index]]].replace('/', '.');
			if (isDirectCall(caller, owner)) {
				result.add(caller + " -> " + owner);
			}
		}
	}

	private static boolean isDirectCall(String caller, String owner) {
		if (caller.equals(ViewContext.class.getName())) {
			return false;
		}
		Class<?> ownerClass = load(owner);
		if (ownerClass == null || !UIElement.class.isAssignableFrom(ownerClass)) {
			return false;
		}
		Class<?> callerClass = load(caller);
		// An element delegating to the implementation of its super class.
		return callerClass == null || callerClass == ownerClass || !ownerClass.isAssignableFrom(callerClass);
	}

	private static Class<?> load(String name) {
		try {
			return Class.forName(name, false, ControlCreationCalls.class.getClassLoader());
		} catch (ClassNotFoundException | LinkageError ex) {
			return null;
		}
	}

}
