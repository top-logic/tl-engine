/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.basic;

import java.io.IOException;

import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.template.WithProperties;

/**
 * Model of the template {@link Icons#VERTICAL_SIZABLE_CONTROL_TEMPLATE}: a content whose height the
 * user can adjust.
 */
public interface VerticalSizable extends WithProperties {

	/**
	 * Writes the control content.
	 */
	@TemplateVariable("content")
	void writeContent(DisplayContext context, TagWriter out) throws IOException;

	/**
	 * Returns the controls maximal height.
	 */
	@TemplateVariable("maxHeight")
	double getMaxHeight();

}
