/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout;

import java.io.IOException;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.defaults.InstanceDefault;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.basic.ResourceRenderer;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.basic.XMLTag;
import com.top_logic.layout.form.FormConstants;

/**
 * {@link ResourceRenderer} for {@link Resource}s, that just renders the image with the label as
 * alternative text and as tooltip, if no tooltip is set explicit.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class IconResourceRenderer extends ResourceRenderer<IconResourceRenderer.Config> {

	/**
	 * Special {@link com.top_logic.layout.Resource.Provider} for displaying a {@link Resource} just as icon.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	public static class IconResources extends Resource.Provider {

		@Override
		public String getLabel(Object object) {
			return null;
		}

		@Override
		public String getTooltip(Object object) {
			String tooltip = super.getTooltip(object);
			if (StringServices.isEmpty(tooltip)) {
				// getLabel is overridden.
				tooltip = super.getLabel(object);
			}
			return tooltip;
		}
	}

	/**
	 * Typed configuration interface definition for {@link IconResourceRenderer}.
	 * 
	 * @author <a href="mailto:dbu@top-logic.com">dbu</a>
	 */
	public interface Config extends ResourceRenderer.Config<IconResourceRenderer> {

		@Override
		@InstanceDefault(IconResources.class)
		ResourceProvider getResourceProvider();

	}

	/**
	 * Create a {@link IconResourceRenderer}.
	 * 
	 * @param context
	 *        the {@link InstantiationContext} to create the new object in
	 * @param config
	 *        the configuration object to be used for instantiation
	 */
	public IconResourceRenderer(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	protected void writeImage(DisplayContext context, TagWriter out, Object aValue, ThemeImage image)
			throws IOException {
		String altText;
		if (aValue instanceof Resource) {
			ResKey label = ((Resource) aValue).getLabel();
			altText = StringServices.nonNull(context.getResources().getString(label));
		} else {
			altText = StringServices.EMPTY_STRING;
		}
		XMLTag tag = image.toIcon();
		tag.beginBeginTag(context, out);
		out.writeAttribute(CLASS_ATTR, FormConstants.TYPE_IMAGE_CSS_CLASS);
		out.writeAttribute(ALT_ATTR, altText);
		out.writeAttribute(TITLE_ATTR, StringServices.EMPTY_STRING); // Avoid popup for IE
		out.writeAttribute(BORDER_ATTR, 0);
		tag.endEmptyTag(context, out);
	}

}
