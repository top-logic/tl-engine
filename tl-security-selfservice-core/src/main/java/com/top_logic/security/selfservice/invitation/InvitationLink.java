/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.security.selfservice.invitation;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

import com.top_logic.base.accesscontrol.ApplicationPages;
import com.top_logic.basic.AliasManager;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.layout.ContentHandlersRegistry;
import com.top_logic.security.selfservice.model.Invitation;
import com.top_logic.util.error.TopLogicException;

/**
 * The link of an {@link Invitation}, the page of the application where the invited person accepts
 * it.
 *
 * <p>
 * The link is the {@link ApplicationAddress address} of the application (the public address
 * {@link AliasManager#HOST}, variable <code>tl_host</code>, or without one the address of the
 * current request, and its context path {@link AliasManager#APP_CONTEXT}), the
 * {@link Config#getPage() page}, the {@link Invitation#getId() token} of the invitation in the
 * request parameter {@link #INVITATION_PARAMETER} and the
 * {@link InvitationModule#invitationLanguage(Invitation) language of the invitation} in the request
 * parameter {@link ContentHandlersRegistry#LANG_PARAMETER}, e.g.
 * <code>https://app.example.com/app/servlet/LayoutServlet?invitation=0123abcd-...&amp;lang=de</code>.
 * The invited person, who has no account yet, sees the page in the language of the mail.
 * With a configured public address, the link does not depend on a current request and can be built
 * in any context, e.g. from a scheduled script.
 * </p>
 */
public class InvitationLink<C extends InvitationLink.Config<?>> extends AbstractConfiguredInstance<C> {

	/**
	 * Request parameter of the link holding the {@link Invitation#getId() token} of the
	 * {@link Invitation}.
	 */
	public static final String INVITATION_PARAMETER = "invitation";

	/**
	 * Configuration options for {@link InvitationLink}.
	 */
	public interface Config<I extends InvitationLink<?>> extends PolymorphicConfiguration<I> {

		/** Configuration name for {@link #getPage()}. */
		String PAGE = "page";

		/**
		 * The page the link leads to, a path below the context path of the application starting
		 * with <code>/</code>, e.g. <code>/servlet/LayoutServlet</code>. It may have a query string.
		 *
		 * <p>
		 * The page receives the token of the invitation in the request parameter
		 * {@link InvitationLink#INVITATION_PARAMETER} and its language in the request parameter
		 * {@link ContentHandlersRegistry#LANG_PARAMETER}. Without a value, the link leads to the
		 * {@link ApplicationPages.Config#getLayoutServletPath() layout servlet} of the classic user
		 * interface, whose login accepts the invitation.
		 * </p>
		 */
		@Name(PAGE)
		@Nullable
		String getPage();

	}

	/**
	 * Creates a {@link InvitationLink} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public InvitationLink(InstantiationContext context, C config) {
		super(context, config);
	}

	/**
	 * The absolute URL of the link for the given {@link Invitation}.
	 *
	 * @throws TopLogicException
	 *         If the public address of the application is not configured.
	 */
	public String url(Invitation invitation) {
		return publicAddress() + ApplicationAddress.contextPath() + path(invitation);
	}

	/**
	 * The link for the given {@link Invitation} relative to the context path of the application,
	 * starting with <code>/</code>.
	 */
	public String path(Invitation invitation) {
		String page = page();
		// The language tag, not the language alone: a supported locale with a country is found by
		// its complete tag only.
		String language = InvitationModule.invitationLanguage(invitation).toLanguageTag();
		return page
			+ (page.indexOf('?') < 0 ? '?' : '&') + parameter(INVITATION_PARAMETER, invitation.getId())
			+ '&' + parameter(ContentHandlersRegistry.LANG_PARAMETER, language);
	}

	private static String parameter(String name, String value) {
		return name + "=" + URLEncoder.encode(value, StandardCharsets.UTF_8);
	}

	/**
	 * The page the link leads to, a path below the context path of the application.
	 *
	 * @see Config#getPage()
	 */
	protected String page() {
		String page = getConfig().getPage();
		if (StringServices.isEmpty(page)) {
			return ApplicationPages.getInstance().getLayoutServletPath();
		}
		return page;
	}

	/**
	 * The public address of the application (scheme, host and optional port) without a trailing
	 * slash.
	 *
	 * @throws TopLogicException
	 *         If the public address of the application is not configured and there is no current
	 *         request.
	 *
	 * @see ApplicationAddress#publicAddress()
	 */
	protected String publicAddress() {
		return ApplicationAddress.publicAddress();
	}

}
