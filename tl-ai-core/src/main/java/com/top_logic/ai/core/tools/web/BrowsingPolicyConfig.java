/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.web;

import java.util.List;
import java.util.Map;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ExternallyNamed;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.annotation.Container;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Hidden;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.Ref;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.basic.config.container.ConfigPart;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.layout.form.values.edit.annotation.OpenEntries;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.form.values.edit.annotation.TitleProperty;
import com.top_logic.ai.core.security.AllSecurityRoles;

/*
 * Issue #347. Every JavaDoc comment in this file is exported to META-INF/messages_en.properties by
 * the build's doclet and shown as the label and tooltip of the corresponding field in the service
 * editor, so its audience is an administrator, not a developer: short sentences saying what a
 * setting does and what happens when it is left out. The design rationale belongs in comments like
 * this one, which the doclet does not export.
 *
 * WHY THIS IS NOT the browser tool's allowed-domains/blocked-domains. Those answer "which origins
 * may the BROWSER reach", as one list for the whole installation. This answers "which origins may
 * THIS USER'S agent run reach", for every route out of the application - browser, webFetch and
 * webSearch - and it varies per security role. The two compose: both have to permit an origin, and
 * neither can relax UrlSafety, which is the inner SSRF check and is not configurable at all.
 *
 * WHY THE PATTERN SYNTAX DIFFERS from allowed-domains. There an entry matches the host and every
 * sub-domain of it, with no way to say "this host only". Here "docs.example.com" is the host and
 * nothing else, and "*.example.com" is the sub-domains. An origin policy is written to carve narrow
 * exceptions out of a deny-by-default, and a syntax whose only form silently includes every
 * sub-domain cannot express one.
 *
 * The full shape an administrator writes:
 *
 * <config service-class="com.top_logic.ai.core.tools.web.WebToolsService">
 *     <instance>
 *         <browsing default="research">
 *             <policies>
 *                 <policy name="open"/>
 *                 <policy name="research" access="deny">
 *                     <origins>
 *                         <origin host="docs.oracle.com"/>
 *                         <origin host="*.top-logic.com" downloads="deny"/>
 *                     </origins>
 *                 </policy>
 *             </policies>
 *             <roles>
 *                 <role name="SalesAssistantUser" policy="open"/>
 *             </roles>
 *         </browsing>
 *     </instance>
 * </config>
 */

/**
 * Which websites the agents may open.
 *
 * <p>
 * A rule set states which websites are allowed. It applies to the users with a role, or to all
 * users without a named role. While no rule set is chosen, every website is allowed.
 * </p>
 *
 * @implNote The section binds every way out of the application: the web search, the tool for
 *           reading a web page and the browser. It is the ceiling, so a domain list an agent
 *           passes to a web search can only narrow it. {@link UrlSafety} is enforced independently
 *           and cannot be configured.
 */
@Label("Allowed websites")
@DisplayOrder({
	BrowsingPolicyConfig.POLICIES,
	BrowsingPolicyConfig.ROLES,
	BrowsingPolicyConfig.DEFAULT,
})
public interface BrowsingPolicyConfig extends ConfigurationItem {

	/**
	 * Configuration property name for {@link #getDefault()}.
	 *
	 * @see #getDefault()
	 */
	String DEFAULT = "default";

	/**
	 * Configuration property name for {@link #getPolicies()}.
	 *
	 * @see #getPolicies()
	 */
	String POLICIES = "policies";

	/**
	 * Configuration property name for {@link #getRoles()}.
	 *
	 * @see #getRoles()
	 */
	String ROLES = "roles";

	/**
	 * The rule set for a user who has none of the roles named under {@link #getRoles()}, and for a
	 * run without a user.
	 *
	 * <p>
	 * If this field is empty, every website is allowed for such a user.
	 * </p>
	 *
	 * @implNote An application that configures nothing here has always let such a user open every
	 *           public address, so the empty value keeps that.
	 *
	 * @see #DEFAULT
	 */
	@Name(DEFAULT)
	@Nullable
	@Label("Without a named role")
	@Options(fun = RuleSetNames.class, args = @Ref(POLICIES))
	@UnrestrictedIfEmpty
	String getDefault();

	/**
	 * Setter for {@link #getDefault()}.
	 */
	void setDefault(String value);

	/**
	 * The rule sets of this application.
	 *
	 * <p>
	 * A rule set states which websites are allowed and which are forbidden. It applies only where
	 * it is chosen: under {@link #getRoles()} for the users with a role, or under
	 * {@link #getDefault()} for the other users.
	 * </p>
	 *
	 * @see #POLICIES
	 */
	@Name(POLICIES)
	@Key(Policy.NAME_ATTRIBUTE)
	@EntryTag("policy")
	@Label("Rule sets")
	Map<String, Policy> getPolicies();

	/**
	 * Which rule set applies to the users with a role.
	 *
	 * <p>
	 * For a user with several of the roles named here, all their rule sets apply together: a
	 * website is allowed only if each of these rule sets allows it. One more role therefore never
	 * allows more.
	 * </p>
	 *
	 * @see #ROLES
	 */
	@Name(ROLES)
	@Key(RolePolicy.NAME_ATTRIBUTE)
	@EntryTag("role")
	@Label("Per role")
	@OpenEntries
	Map<String, RolePolicy> getRoles();

	/**
	 * Whether the agents may open a website.
	 */
	enum Access implements ExternallyNamed {

		/** The agents may open the website. */
		@Label("Allowed")
		ALLOW("allow"),

		/** The agents may not open the website. */
		@Label("Forbidden")
		DENY("deny");

		private final String _externalName;

		private Access(String externalName) {
			_externalName = externalName;
		}

		@Override
		public String getExternalName() {
			return _externalName;
		}
	}

	/**
	 * Whether a file is saved that a page starts to download in the browser of an agent.
	 */
	enum DownloadAccess implements ExternallyNamed {

		/**
		 * A file is saved if the agents may open the website, and not saved if they may not.
		 *
		 * @implNote This is what an entry of a configuration file means that does not mention
		 *           downloads.
		 */
		@Label("As the website itself")
		AS_ACCESS("as-access"),

		/** A file is saved, if the agents may open the website at all. */
		@Label("Allowed")
		ALLOW("allow"),

		/** No file is saved. The agents can still read the website, if they may open it. */
		@Label("Forbidden")
		DENY("deny");

		private final String _externalName;

		private DownloadAccess(String externalName) {
			_externalName = externalName;
		}

		@Override
		public String getExternalName() {
			return _externalName;
		}
	}

	/**
	 * A rule set: what applies to all websites, and the domains for which something else applies.
	 */
	@Label("Rule set")
	@DisplayOrder({
		Policy.NAME_ATTRIBUTE,
		Policy.ACCESS,
		Policy.DOWNLOADS,
		Policy.ORIGINS,
	})
	interface Policy extends NamedConfigMandatory {

		/**
		 * Configuration property name for {@link #getAccess()}.
		 *
		 * @see #getAccess()
		 */
		String ACCESS = "access";

		/**
		 * Configuration property name for {@link #getDownloads()}.
		 *
		 * @see #getDownloads()
		 */
		String DOWNLOADS = "downloads";

		/**
		 * Configuration property name for {@link #getOrigins()}.
		 *
		 * @see #getOrigins()
		 */
		String ORIGINS = "origins";

		/**
		 * The name under which this rule set is chosen for a role or for the users without a named
		 * role.
		 *
		 * @see NamedConfigMandatory#getName()
		 */
		@Override
		String getName();

		/**
		 * Whether the agents may open a website that no exception of this rule set names.
		 *
		 * <p>
		 * With {@link Access#ALLOW}, the exceptions name the websites that are forbidden. With
		 * {@link Access#DENY}, the agents may open only the websites that the exceptions allow.
		 * </p>
		 *
		 * @see #ACCESS
		 */
		@Name(ACCESS)
		@FormattedDefault("allow")
		@Label("All other websites")
		Access getAccess();

		/**
		 * Setter for {@link #getAccess()}.
		 */
		void setAccess(Access value);

		/**
		 * Whether a file is saved that a page starts to download in the browser of an agent, for a
		 * website that no exception of this rule set names.
		 *
		 * <p>
		 * Choose {@link DownloadAccess#DENY} for a rule set whose users read the web but take no
		 * file from it.
		 * </p>
		 *
		 * @see #DOWNLOADS
		 */
		@Name(DOWNLOADS)
		@Label("File downloads from all other websites")
		DownloadAccess getDownloads();

		/**
		 * Setter for {@link #getDownloads()}.
		 */
		void setDownloads(DownloadAccess value);

		/**
		 * The domains for which this rule set states something else than for all other websites.
		 *
		 * <p>
		 * An exception that forbids always wins: a website that matches an exception that forbids
		 * and an exception that allows is forbidden.
		 * </p>
		 *
		 * @see #ORIGINS
		 */
		@Name(ORIGINS)
		@EntryTag("origin")
		@DefaultContainer
		@Label("Exceptions")
		List<OriginRule> getOrigins();
	}

	/**
	 * What a rule set states for the websites of one domain.
	 */
	@Label("Exception")
	@TitleProperty(name = OriginRule.HOST)
	@DisplayOrder({
		OriginRule.HOST,
		OriginRule.ACCESS,
		OriginRule.DOWNLOADS,
	})
	interface OriginRule extends ConfigurationItem {

		/**
		 * Configuration property name for {@link #getHost()}.
		 *
		 * @see #getHost()
		 */
		String HOST = "host";

		/**
		 * Configuration property name for {@link #getAccess()}.
		 *
		 * @see #getAccess()
		 */
		String ACCESS = "access";

		/**
		 * Configuration property name for {@link #getDownloads()}.
		 *
		 * @see #getDownloads()
		 */
		String DOWNLOADS = "downloads";

		/**
		 * The domain of the websites this exception applies to, for example
		 * <code>docs.example.com</code> or <code>*.example.com</code>.
		 *
		 * <p>
		 * A name without star applies to exactly this address, not to the addresses below it.
		 * <code>*.example.com</code> applies to every address below <code>example.com</code>, such
		 * as <code>www.example.com</code>, but not to <code>example.com</code> itself. Enter two
		 * exceptions to cover both.
		 * </p>
		 *
		 * @see #HOST
		 */
		@Name(HOST)
		@Mandatory
		@Label("Domain")
		String getHost();

		/**
		 * Setter for {@link #getHost()}.
		 */
		void setHost(String value);

		/**
		 * Whether the agents may open the websites of this domain.
		 *
		 * @see #ACCESS
		 */
		@Name(ACCESS)
		@FormattedDefault("allow")
		Access getAccess();

		/**
		 * Setter for {@link #getAccess()}.
		 */
		void setAccess(Access value);

		/**
		 * Whether a file is saved that a page of this domain starts to download in the browser of
		 * an agent.
		 *
		 * <p>
		 * No file is saved from a domain that the agents may not open, whatever is chosen here.
		 * </p>
		 *
		 * @see #DOWNLOADS
		 */
		@Name(DOWNLOADS)
		@Label("File downloads")
		DownloadAccess getDownloads();

		/**
		 * Setter for {@link #getDownloads()}.
		 */
		void setDownloads(DownloadAccess value);
	}

	/**
	 * The rule set that applies to the users with one role.
	 */
	@Label("Rule set of a role")
	@DisplayOrder({
		RolePolicy.NAME_ATTRIBUTE,
		RolePolicy.POLICY,
	})
	interface RolePolicy extends NamedConfigMandatory, ConfigPart {

		/**
		 * Configuration property name for {@link #getPolicy()}.
		 *
		 * @see #getPolicy()
		 */
		String POLICY = "policy";

		/**
		 * Configuration property name for {@link #getBrowsing()}.
		 *
		 * @see #getBrowsing()
		 */
		String BROWSING = "browsing";

		/**
		 * The settings of the allowed websites that this entry is part of.
		 *
		 * @implNote Not stored. It lets {@link #getPolicy()} offer the rule sets of the
		 *           configuration that is being edited.
		 */
		@Container
		@Name(BROWSING)
		@Hidden
		BrowsingPolicyConfig getBrowsing();

		/**
		 * The role whose users the rule set applies to.
		 *
		 * @implNote Redeclared from {@link NamedConfigMandatory} only to carry the option
		 *           annotation; the property itself is inherited.
		 *
		 * @see AllSecurityRoles
		 */
		@Override
		@Options(fun = AllSecurityRoles.class)
		@Label("Role")
		String getName();

		/**
		 * The rule set that applies to the users with this role, one of the
		 * {@link BrowsingPolicyConfig#getPolicies() rule sets} of this form.
		 *
		 * <p>
		 * The service does not start while a role names a rule set that does not exist.
		 * </p>
		 *
		 * @see #POLICY
		 */
		@Name(POLICY)
		@Mandatory
		@Label("Rule set")
		@Options(fun = RuleSetNames.class, args = @Ref({ BROWSING, BrowsingPolicyConfig.POLICIES }))
		String getPolicy();

		/**
		 * Setter for {@link #getPolicy()}.
		 */
		void setPolicy(String value);
	}
}
