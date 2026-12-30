/*
 * SPDX-FileCopyrightText: 2016 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.execution;

import com.top_logic.basic.i18n.CustomKey;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.layout.I18NConstantsBase;
import com.top_logic.layout.ResPrefix;

/**
 * Internationalization constants for this package.
 *
 * @see ResPrefix
 * @see ResKey
 */
@SuppressWarnings("javadoc")
public class I18NConstants extends I18NConstantsBase {

	public static ResKey NOT_INSIDE_TEMPLATE_LAYOUT_ERROR;

	public static ResKey NO_TEMPLATE_LAYOUT_ERROR;

	@CustomKey("tl.executable.not.allowed")
	public static ResKey ERROR_NO_PERMISSION;

	@CustomKey("tl.executable.disabled")
	public static ResKey ERROR_DISABLED;

	@CustomKey("tl.executable.hidden")
	public static ResKey ERROR_HIDDEN;

	@CustomKey("tl.executable.disabled.historicData")
	public static ResKey ERROR_HISTORIC_DATA;

	@CustomKey("tl.executable.disabled.currentData")
	public static ResKey ERROR_CURRENT_DATA;

	@CustomKey("tl.executable.noExecNoCurrentRevision")
	public static ResKey ERROR_NO_CURRENT_DATA;

	@CustomKey("tl.executable.noExecInvalid")
	public static ResKey ERROR_INVALID_MODEL;

	@CustomKey("tl.executable.noExecLicenceExpired")
	public static ResKey ERROR_LICENCE_EXPIRED;

	@CustomKey("tl.executable.noExecNoModel")
	public static ResKey ERROR_NO_MODEL;

	@CustomKey("tl.executable.noExecRestrictedUser")
	public static ResKey ERROR_RESTRICTED_USER;

	@CustomKey("tl.executable.disabled.noModel")
	public static ResKey ERROR_NO_MODEL_2;

	public static ResKey ERROR_TRANSIENT_OBJECT;

	/**
	 * @en Whether the object can be deleted could not be determined because of an internal error.
	 */
	public static ResKey ERROR_DELETE_CHECK_FAILED;

	/**
	 * @en {0}: {1}
	 */
	public static ResKey2 ERROR_DELETE_REFUSED__OBJECT_REASON;

	public static ResKey ERROR_LICENSE_INVALID;

	public static ResKey ERROR_NO_SELECTION;

	public static ResKey ERROR_MODEL_NOT_SUPPORTED;

	public static ResKey ERROR_NO_CONTENT_AVAILABLE;

	public static ResKey ERROR_FUNCTIONALITY_DISABLED;

	public static ResKey1 ERROR_OCCURRED__MESSAGE;

	public static ResKey ERROR_INVALID_ID;

	public static ResKey2 ERROR_NOT_A_CHECKER__COMPONENT_LOCATION;

	public static ResKey ERROR_EDIT_MULTI_SELECTION;

	public static ResKey1 ERROR_IS_NOT_MODEL_PART;

	static {
		initConstants(I18NConstants.class);
	}
}
