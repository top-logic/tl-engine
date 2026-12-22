/*
 * SPDX-FileCopyrightText: 2016 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.provider.label;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.AbstractResourceProvider;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.ResourceProvider;
import com.top_logic.util.Resources;

/**
 * A {@link LabelProvider} for {@link Class Classes} that uses {@link Class#getName()}.
 * 
 * <p>
 * As {@link ResourceProvider}, it explains a class by the tooltip of its resource key, the
 * documentation of the class, e.g. in the tooltip of an option of a selection of implementation
 * classes.
 * </p>
 * 
 * @author <a href="mailto:jst@top-logic.com">Jan Stolzenburg</a>
 */
public class ClassLabelProvider extends AbstractResourceProvider {

	@Override
	public String getLabel(Object object) {
		if (object == null) {
			return null;
		}

		Class<?> clazz = (Class<?>) object;
		String i18nName = i18nName(clazz);

		if (i18nName == null) {
			return technicalName(clazz);
		} else {
			return i18nName + " (" + simpleName(clazz) + ")";
		}
	}

	/**
	 * The label of the given class without its technical name: the name its
	 * {@link ResKey#forClass(Class) resource key} gives it, its {@link #simpleName(Class) simple
	 * name} for a class without one.
	 *
	 * <p>
	 * For a display that shows the technical name elsewhere, e.g. in the tooltip, see
	 * {@link #getLabel(Object)} for the label naming both.
	 * </p>
	 */
	public static String plainLabel(Class<?> clazz) {
		String i18nName = i18nName(clazz);
		return i18nName == null ? technicalName(clazz) : i18nName;
	}

	private static String i18nName(Class<?> clazz) {
		return Resources.getInstance().getString(ResKey.forClass(clazz), null);
	}

	private static String technicalName(Class<?> clazz) {
		if (clazz.isArray()) {
			return simpleName(clazz.getComponentType()) + "[]";
		} else {
			return simpleName(clazz);
		}
	}

	/**
	 * The tooltip of the {@link ResKey#forClass(Class) resource key} of the given class, the
	 * documentation of the class; {@code null} for a class without one.
	 */
	@Override
	public String getTooltip(Object object) {
		if (!(object instanceof Class<?> clazz)) {
			return null;
		}
		return Resources.getInstance().getString(ResKey.forClass(clazz).tooltip(), null);
	}

	/**
	 * Computes something similar to {@link Class#getSimpleName()} that is safe against classes with
	 * missing dependencies.
	 * 
	 * <p>
	 * The regular {@link Class#getSimpleName()} cannot be computed for an inner {@link Class} of a
	 * class extending a class that is missing on the class path. In that situation, a
	 * {@link NoClassDefFoundError} occurs. Such situation can happen in an application in
	 * development mode, where test classes are on the class path, but the JUnit library is not.
	 * </p>
	 * 
	 * @param clazz
	 *        The class to compute some simple name for.
	 * @return The class name without the package or context name.
	 */
	public static String simpleName(Class<?> clazz) {
		String className = clazz.getName();
		int idx = className.lastIndexOf('.');
		if (idx < 0) {
			return className.replace('$', '.');
		} else {
			return className.substring(idx + 1).replace('$', '.');
		}
	}

}
