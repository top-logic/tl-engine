/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

/**
 * The logic of the agent activity monitor, independent of the user interface showing it.
 *
 * <p>
 * A view of the monitor calls the TL-Script functions <code>aiActivity...</code> of
 * {@link com.top_logic.ai.core.activity.AgentActivityFunctions} and
 * {@link com.top_logic.ai.core.activity.ActivityPeriodFunctions}. They read the recorded runs of an
 * {@link com.top_logic.ai.core.activity.ActivityPeriod}, and what was consumed in it from the
 * {@link com.top_logic.ai.core.execution.UsageLedger}, and compute the numbers and the charts of
 * the monitor. What belongs to a single run, session, turn or question - such as its duration - is a
 * derived attribute of the model <code>tl.ai.execution</code> instead.
 * </p>
 */
package com.top_logic.ai.core.activity;
