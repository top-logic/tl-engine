/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.basic;

import java.io.IOException;
import java.util.Collection;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.knowledge.gui.layout.LayoutConfig;
import com.top_logic.knowledge.wrap.exceptions.WrapperRuntimeException;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.Flavor;
import com.top_logic.layout.Renderer;
import com.top_logic.layout.ResourceProvider;
import com.top_logic.layout.form.FormConstants;
import com.top_logic.layout.provider.MetaResourceProvider;
import com.top_logic.layout.tooltip.OverlibTooltipFragmentGenerator;
import com.top_logic.mig.html.HTMLConstants;
import com.top_logic.mig.html.Media;

/**
 * {@link Renderer} that displays an object with the {@link ResourceProvider#getImage(Object, Flavor)
 * image}, the {@link ResourceProvider#getLabel(Object) label}, and the
 * {@link ResourceProvider#getTooltip(Object) tooltip} of the {@link MetaResourceProvider}.
 */
public class ResourceLabelRenderer implements Renderer<Object>, HTMLConstants {

	/**
	 * Singleton {@link ResourceLabelRenderer} instance.
	 */
	public static final ResourceLabelRenderer INSTANCE = new ResourceLabelRenderer();

	private ResourceLabelRenderer() {
		// Singleton constructor.
	}

	@Override
	public void write(DisplayContext context, TagWriter out, Object value) throws IOException {
		if (value == null) {
			return;
		}
		if (value instanceof HTMLFragment fragment) {
			fragment.write(context, out);
		} else if (value instanceof Collection<?> collection) {
			writeCollection(context, out, collection);
		} else {
			writeObject(context, out, value);
		}
	}

	private void writeCollection(DisplayContext context, TagWriter out, Collection<?> collection) throws IOException {
		if (collection.isEmpty()) {
			out.writeText(NBSP);
			return;
		}
		String separator = ApplicationConfig.getInstance().getConfig(LayoutConfig.class).getCollectionSeparator();
		boolean first = true;
		for (Object element : collection) {
			if (first) {
				first = false;
			} else {
				out.beginBeginTag(SPAN);
				out.writeAttribute(CLASS_ATTR, "tl-separator");
				out.endBeginTag();
				out.writeText(separator);
				out.endTag(SPAN);
			}
			write(context, out, element);
		}
	}

	private void writeObject(DisplayContext context, TagWriter out, Object value) throws IOException {
		ResourceProvider resources = MetaResourceProvider.INSTANCE;
		String label;
		String tooltip;
		String cssClass;
		try {
			label = resources.getLabel(value);
			tooltip = context.getOutputMedia() == Media.PDF ? null : resources.getTooltip(value);
			cssClass = resources.getCssClass(value);
		} catch (WrapperRuntimeException ex) {
			// A deleted object has no display.
			return;
		}

		boolean hasElement = tooltip != null || cssClass != null;
		if (hasElement) {
			out.beginBeginTag(SPAN);
			out.writeAttribute(CLASS_ATTR, cssClass);
			if (tooltip != null) {
				OverlibTooltipFragmentGenerator.INSTANCE.writeTooltipAttributes(context, out, tooltip);
			}
			out.endBeginTag();
		}
		ThemeImage image = resources.getImage(value, Flavor.DEFAULT);
		if (image != null) {
			ThemeImage resolved = image.resolve();
			if (resolved != ThemeImage.none()) {
				writeTypeImage(context, out, resolved);
			}
		}
		if (label != null) {
			out.writeText(label.isBlank() ? NBSP : label);
		}
		if (hasElement) {
			out.endTag(SPAN);
		}
	}

	/**
	 * Writes the image representing the type of an object.
	 */
	public static void writeTypeImage(DisplayContext context, TagWriter out, ThemeImage image) throws IOException {
		XMLTag tag = image.toIcon();
		tag.beginBeginTag(context, out);
		out.writeAttribute(CLASS_ATTR, FormConstants.TYPE_IMAGE_CSS_CLASS);
		out.writeAttribute(ALT_ATTR, StringServices.EMPTY_STRING);
		out.writeAttribute(TITLE_ATTR, StringServices.EMPTY_STRING); // Avoid popup for IE
		out.writeAttribute(BORDER_ATTR, 0);
		tag.endEmptyTag(context, out);
	}

	@Override
	public <X> Renderer<? super X> generic(Class<X> expectedType) {
		return this;
	}

}
