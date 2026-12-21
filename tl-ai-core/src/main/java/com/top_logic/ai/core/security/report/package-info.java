/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

/**
 * Reports on the tool access policy for an administrator: which tools there are and who reaches them,
 * and what the agents of one account or role may use.
 *
 * <p>
 * {@link com.top_logic.ai.core.security.report.ToolCatalogReport} answers for the <em>saved</em>
 * policy, {@link com.top_logic.ai.core.security.report.EffectiveAccessReport} for the <em>running</em>
 * service. Nothing here decides who may do what, and nothing depends on a user interface: the reports
 * are rows and sentences, which the views of the classic UI and of the React UI display.
 * </p>
 */
package com.top_logic.ai.core.security.report;
