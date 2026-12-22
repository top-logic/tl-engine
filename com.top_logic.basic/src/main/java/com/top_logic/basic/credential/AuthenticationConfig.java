/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.credential;

import java.util.List;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.ImplementationClassDefault;

/**
 * Configuration mixin of a consumer of an external service that takes its authentication as one
 * list.
 *
 * <p>
 * Each entry is one kind of {@link Authentication} with its own options: an {@link ApiKey} sent in
 * the header the service expects, a key in another header ({@link HeaderCredentials}), user and
 * password ({@link BasicCredentials}), an access token of a token provider, a
 * {@link ClientTLS client certificate}. Several entries are combined:
 * </p>
 *
 * <pre>
 * &lt;authentication&gt;
 *   &lt;client-tls&gt;
 *     &lt;cert name="my_service_cert"/&gt;
 *     &lt;key name="my_service_key"/&gt;
 *   &lt;/client-tls&gt;
 *   &lt;api-key&gt;
 *     &lt;secret name="my_service_api_key"/&gt;
 *   &lt;/api-key&gt;
 * &lt;/authentication&gt;
 * </pre>
 *
 * <p>
 * An empty list means no authentication.
 * </p>
 *
 * @see Authentications#create(com.top_logic.basic.config.InstantiationContext, String, List, String,
 *      String) Instantiating the list.
 */
public interface AuthenticationConfig extends ConfigurationItem {

	/**
	 * @see #getAuthentication()
	 */
	String AUTHENTICATION = "authentication";

	/**
	 * How the consumer authenticates at the service.
	 *
	 * <p>
	 * All entries are applied together: the credentials of all entries are added to each request
	 * in their order, a client certificate secures the connection. At most one entry may be a
	 * client certificate. If empty, the requests are sent without authentication.
	 * </p>
	 *
	 * <p>
	 * A new entry is an {@link ApiKey}, the usual case.
	 * </p>
	 */
	@Name(AUTHENTICATION)
	@ImplementationClassDefault(ApiKey.class)
	List<PolymorphicConfiguration<? extends Authentication>> getAuthentication();

}
