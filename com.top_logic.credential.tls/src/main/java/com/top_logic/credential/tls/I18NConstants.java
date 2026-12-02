/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.credential.tls;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.basic.util.ResKey3;

/**
 * Internationalization constants for this package.
 */
@SuppressWarnings("javadoc")
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en CA certificate
	 */
	public static ResKey CA_CERTIFICATE;

	/**
	 * @en client certificate
	 */
	public static ResKey CLIENT_CERTIFICATE;

	/**
	 * @en private key
	 */
	public static ResKey PRIVATE_KEY;

	/**
	 * @en {0} ({1})
	 */
	public static ResKey2 TLS_SECRET__PART_REFERENCE;

	/**
	 * @en {0}, {1}
	 */
	public static ResKey2 TLS_SECRET_LIST__FIRST_REST;

	/**
	 * @en Client TLS needs a CA certificate, a client certificate with its private key, or both, but
	 *     none of them is configured.
	 */
	public static ResKey ERROR_NO_TLS_MATERIAL;

	/**
	 * @en The client certificate and its private key must be configured together, but only one of them
	 *     is configured.
	 */
	public static ResKey ERROR_CLIENT_CERTIFICATE_INCOMPLETE;

	/**
	 * @en The TLS material is incomplete, missing: {0}.
	 */
	public static ResKey1 ERROR_TLS_MATERIAL_MISSING__SECRETS;

	/**
	 * @en The secret "{0}" cannot be read: {1}
	 */
	public static ResKey2 ERROR_TLS_SECRET_UNREADABLE__SECRET_PROBLEM;

	/**
	 * @en The secret "{0}" holds no certificate in PEM format.
	 */
	public static ResKey1 ERROR_NO_CERTIFICATE__SECRET;

	/**
	 * @en The secret "{0}" holds no valid certificate in PEM format ({1}).
	 */
	public static ResKey2 ERROR_INVALID_CERTIFICATE__SECRET_PROBLEM;

	/**
	 * @en The secret "{0}" holds no unencrypted private key in PEM format.
	 */
	public static ResKey1 ERROR_NO_PRIVATE_KEY__SECRET;

	/**
	 * @en The secret "{0}" holds no valid private key in PEM format ({1}).
	 */
	public static ResKey2 ERROR_INVALID_PRIVATE_KEY__SECRET_PROBLEM;

	/**
	 * @en The secrets "{0}" and "{1}" cannot be combined into a key store ({2}).
	 */
	public static ResKey3 ERROR_NO_KEY_STORE__CERT_KEY_PROBLEM;

	static {
		initConstants(I18NConstants.class);
	}
}
