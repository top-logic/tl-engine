/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.ai.core.tools.model;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Resource keys of the test models {@code test.objectedit} and {@code test.reactions}, which
 * {@link com.top_logic.ai.core.tools.model.TestObjectEditTool} and
 * {@link com.top_logic.ai.core.tools.model.TestModelReactions} work on; their texts are in the test bundle {@code testTlAiCoreMessages}.
 */
@SuppressWarnings("javadoc")
public class I18NConstants extends I18NConstantsBase {

	public static ResKey ARCHIVE_IS_KEPT;

	public static ResKey STEP_IS_REFUSED;

	public static ResKey TAG_OF_ANOTHER_AREA;

	static {
		initConstants(I18NConstants.class);
	}
}
