/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.config;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import junit.framework.TestCase;

import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.ai.tool.api.AnnotatedTools;
import com.top_logic.ai.tool.api.I18NConstants;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.basic.util.ResKey;

/**
 * Tests the tools {@link LayoutTemplateTool} offers.
 */
@SuppressWarnings("javadoc")
public class TestLayoutTemplateTool extends TestCase {

	/** The schema of a template is a tool of its own next to the ones listing and creating. */
	public void testOfferedTools() {
		Set<String> names = new TreeSet<>();
		for (Tool tool : AnnotatedTools.from(new LayoutTemplateTool())) {
			names.add(tool.name());
		}
		assertEquals(Set.of("createLayout", "getLayout", "getLayoutTemplateSchema", "getTopLevelLayoutKey",
			"listLayoutTemplates"), names);
	}

	/** The writing tool describes its calls for the revision log, also without arguments. */
	public void testWritingToolDescribesItsCalls() {
		int writing = 0;
		for (Tool tool : AnnotatedTools.from(new LayoutTemplateTool())) {
			if (!tool.mode().writesApplicationState()) {
				continue;
			}
			writing++;
			ResKey message = ToolCatalog.commitMessage(tool, Map.of(), ToolContext.EMPTY);
			assertNotNull(tool.name(), message);
			assertFalse(tool.name() + " says only its name.",
				I18NConstants.TOOL_CALL__TOOL.fill(tool.name()).equals(message));
		}
		assertEquals(1, writing);
	}

}
