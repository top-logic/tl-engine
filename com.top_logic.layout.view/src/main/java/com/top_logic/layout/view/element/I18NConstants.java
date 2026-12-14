/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for the {@link com.top_logic.layout.view.element} package.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en The system switches to maintenance mode. Please finish your work in time.
	 */
	public static ResKey MAINTENANCE_NOTICE_PENDING;

	/**
	 * @en The system switches to maintenance mode. {0}
	 */
	public static ResKey1 MAINTENANCE_NOTICE_PENDING__MESSAGE;

	/**
	 * @en The system is in maintenance mode.
	 */
	public static ResKey MAINTENANCE_NOTICE_ACTIVE;

	/**
	 * @en The system is in maintenance mode. {0}
	 */
	public static ResKey1 MAINTENANCE_NOTICE_ACTIVE__MESSAGE;

	/**
	 * @en Your session ends in
	 */
	public static ResKey SESSION_TIMEOUT_NOTICE;

	/**
	 * @en Click here to continue working in this session.
	 */
	public static ResKey SESSION_TIMEOUT_EXTEND;

	/**
	 * @en Open
	 */
	public static ResKey TABLE_ACTIVATE_ROW;

	/**
	 * @en Run
	 */
	public static ResKey TABLE_ROW_COMMAND;

	/**
	 * @en A tree table removes its rows by deleting them: the attribute {0} accepts {1} only.
	 */
	public static ResKey2 ERROR_TREE_TABLE_REMOVES_BY_DELETING__ATTRIBUTE_VALUE;

	/**
	 * @en Open {0}
	 */
	public static ResKey1 TILE_ACTIVATE__TITLE;

	/**
	 * @en Stored the arrangement of a dashboard.
	 */
	public static ResKey STORED_DASHBOARD_ARRANGEMENT;

	/**
	 * @en Moved calendar entry: {0}
	 */
	public static ResKey1 MOVED_CALENDAR_ENTRY__ENTRY;

	/**
	 * @en Changed duration of calendar entry: {0}
	 */
	public static ResKey1 RESIZED_CALENDAR_ENTRY__ENTRY;

	/**
	 * @en Overview
	 */
	public static ResKey ADAPTIVE_DETAIL_HOME;

	/**
	 * @en Views in windows of their own
	 */
	public static ResKey DETACHED_PANELS;

	/**
	 * @en Views shown in browser windows of their own. Choose one to bring its window to the front,
	 *     or to bring it back to its place in the main window.
	 */
	public static ResKey DETACHED_PANELS_TOOLTIP;

	/**
	 * @en {0} views in windows of their own
	 */
	public static ResKey1 DETACHED_PANELS_COUNT__COUNT;

	/**
	 * @en Bring back
	 */
	public static ResKey DETACHED_PANELS_DOCK;

	/**
	 * @en Untitled view
	 */
	public static ResKey DETACHED_PANEL_UNTITLED;

	/**
	 * @en The browser did not open a window for the view, so it stays in its place. Allow this
	 *     application to open pop-up windows to show views in windows of their own.
	 */
	public static ResKey DETACH_WINDOW_BLOCKED;

	static {
		initConstants(I18NConstants.class);
	}
}
