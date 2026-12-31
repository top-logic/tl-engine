/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import com.top_logic.basic.util.ResKey;
import com.top_logic.element.meta.kbbased.AttributedWrapper;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.util.Resources;

/**
 * The implementation of {@link ServiceSignIn}, bound to the type
 * <code>tl.service.signin:ServiceSignIn</code> in the model.
 */
public class ServiceSignInImpl extends AttributedWrapper implements ServiceSignIn {

	/**
	 * Creates a {@link ServiceSignInImpl} for the given persistent object.
	 */
	public ServiceSignInImpl(KnowledgeObject ko) {
		super(ko);
	}

	/**
	 * What the person calls the service, for the derived attribute {@link #CONNECTION_NAME_ATTR}: its
	 * {@link PersonalService#label() label} in the language of the current person, and the account if
	 * the person can have several there.
	 */
	public String connectionName() {
		String service = getService();
		ResKey label = ServiceSignInService.Module.INSTANCE.isActive()
			? ServiceSignInService.getInstance().getLabel(service)
			: ResKey.text(service);
		String account = getAccount();
		return Resources.getInstance()
			.getString(account == null ? label : I18NConstants.SERVICE_WITH_ACCOUNT__SERVICE_ACCOUNT.fill(label, account));
	}

	/**
	 * What kind of service it is and how the person signed in, for the derived attribute
	 * {@link #CONNECTION_KIND_ATTR}.
	 */
	public ResKey connectionKind() {
		PersonalService service = ServiceSignInService.Module.INSTANCE.isActive()
			? ServiceSignInService.getInstance().getService(getService())
			: null;
		return getMethod().getConnectionKind(service == null ? I18NConstants.UNKNOWN_SERVICE_KIND : service.kind());
	}

}
