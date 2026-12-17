/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.security.auth.pac4j.servlet;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.pac4j.core.config.Config;
import org.pac4j.core.context.WebContext;
import org.pac4j.core.profile.CommonProfile;
import org.pac4j.core.profile.ProfileManager;
import org.pac4j.core.profile.UserProfile;
import org.pac4j.jee.context.JEEContext;
import org.pac4j.jee.context.session.JEESessionStore;
import org.pac4j.jee.filter.SecurityFilter;
import org.pac4j.oidc.profile.OidcProfile;
import org.pac4j.oidc.profile.OidcProfileDefinition;

import com.top_logic.base.accesscontrol.ExternalAuthenticationServlet;
import com.top_logic.base.accesscontrol.ExternalIdentity;
import com.top_logic.base.accesscontrol.ExternalUserMapping;
import com.top_logic.base.accesscontrol.Login.InMaintenanceModeException;
import com.top_logic.base.accesscontrol.Login.LoginDeniedException;
import com.top_logic.base.accesscontrol.Login.LoginFailedException;
import com.top_logic.base.accesscontrol.LoginCredentials;
import com.top_logic.base.accesscontrol.VerifiedIdentity;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.basic.DefaultDisplayContext;
import com.top_logic.security.auth.pac4j.config.Pac4jConfigFactory;
import com.top_logic.security.auth.pac4j.config.UserNameExtractor;
import com.top_logic.security.auth.pac4j.login.Pac4jLoginMethod;

/**
 * {@link ExternalAuthenticationServlet} processing a response from the pac4j
 * {@link SecurityFilter}.
 * 
 * <p>
 * The pac4j {@link SecurityFilter} and the {@link Pac4jAuthenticationServlet} are expected to be
 * configured for the same URI. The {@link SecurityFilter} authenticates the user and the
 * {@link Pac4jAuthenticationServlet} fetches the {@link CommonProfile} containing the data of the
 * authenticated user translating the external authentication to a login in a <i>TopLogic</i> application.
 * </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class Pac4jAuthenticationServlet extends ExternalAuthenticationServlet {

	/**
	 * Attributes of a pac4j profile that hold the tokens of the login.
	 *
	 * <p>
	 * They are credentials, not claims about the user, and are not part of the
	 * {@link ExternalIdentity#getClaims() claims} of the identity.
	 * </p>
	 */
	private static final Set<String> TOKEN_ATTRIBUTES = Set.of(
		OidcProfileDefinition.ACCESS_TOKEN,
		OidcProfileDefinition.ID_TOKEN,
		OidcProfileDefinition.REFRESH_TOKEN);

	/**
	 * Adds the parameter {@link Pac4jLoginMethod#CLIENT_PARAM} selecting the pac4j client.
	 */
	@Override
	protected Set<String> getAuthenticationParameters() {
		Set<String> result = new HashSet<>(super.getAuthenticationParameters());
		result.add(Pac4jLoginMethod.CLIENT_PARAM);
		return result;
	}

	@Override
	protected LoginCredentials retrieveLoginCredentials(HttpServletRequest request, HttpServletResponse response)
			throws ForwardRequiredException, LoginDeniedException, LoginFailedException {
		Optional<UserProfile> profileHandle = getUserProfile(request, response);
		if (!profileHandle.isPresent()) {
			throw new LoginDeniedException("No user profile retrieved.");
		}
		return getLoginCredentials(profileHandle);
	}

	private LoginCredentials getLoginCredentials(Optional<UserProfile> profileHandle) {
		return LoginCredentials.fromUser(findAccount(profileHandle.get()));
	}

	/**
	 * The account a login with the given profile opens, as the account mapping of its client
	 * resolves it.
	 */
	private Person findAccount(UserProfile profile) {
		String clientName = profile.getClientName();
		ExternalIdentity identity = createIdentity(profile, getUserName(profile, clientName));
		ExternalUserMapping userMapping = Pac4jConfigFactory.getInstance().getUserMapping(clientName);
		return userMapping.findAccountForIdentity(identity);
	}

	/**
	 * The client and subject of the pac4j profile, with the account resolved through the account
	 * mapping of the client only when the handler of the verification asks for it.
	 */
	@Override
	protected VerifiedIdentity retrieveVerifiedIdentity(HttpServletRequest request, HttpServletResponse response) {
		Optional<UserProfile> profileHandle = getUserProfile(request, response);
		if (!profileHandle.isPresent()) {
			throw new LoginDeniedException("No user profile retrieved.");
		}
		UserProfile profile = profileHandle.get();
		return createVerifiedIdentity(profile, () -> findAccount(profile));
	}

	/**
	 * The {@link VerifiedIdentity} that the given pac4j profile describes.
	 *
	 * <p>
	 * The client is the configured client of the profile's {@link UserProfile#getClientName()
	 * client} (see {@link Pac4jConfigFactory#getConfiguredName(String)}), the subject its
	 * {@link UserProfile#getId() ID}.
	 * </p>
	 *
	 * @param profile
	 *        The profile pac4j has built from the answer of the identity provider.
	 * @param accountResolver
	 *        Resolves the account of the profile when it is asked for.
	 */
	public static VerifiedIdentity createVerifiedIdentity(UserProfile profile, Supplier<Person> accountResolver) {
		return new VerifiedIdentity(Pac4jConfigFactory.getConfiguredName(profile.getClientName()), profile.getId(),
			accountResolver);
	}

	/**
	 * The {@link ExternalIdentity} that the given pac4j profile describes.
	 *
	 * <p>
	 * The {@link ExternalIdentity#getClientName() client name} is the configured client of the
	 * profile's {@link UserProfile#getClientName() client} (see
	 * {@link Pac4jConfigFactory#getConfiguredName(String)}), so that a fresh authentication through
	 * a client derived from it finds the identity a login through the client has stored. The
	 * {@link ExternalIdentity#getSubject() subject} its {@link UserProfile#getId() ID} (for OIDC
	 * the claim <code>sub</code>), and the {@link ExternalIdentity#getClaims() claims} its
	 * {@link UserProfile#getAttributes() attributes} without the tokens of the login.
	 * </p>
	 *
	 * @param profile
	 *        The profile pac4j has built from the answer of the identity provider.
	 * @param userName
	 *        The login name the {@link UserNameExtractor} of the client has extracted from the
	 *        profile.
	 */
	public static ExternalIdentity createIdentity(UserProfile profile, String userName) {
		Map<String, Object> claims = new LinkedHashMap<>(profile.getAttributes());
		claims.keySet().removeAll(TOKEN_ATTRIBUTES);
		String clientName = Pac4jConfigFactory.getConfiguredName(profile.getClientName());
		return new ExternalIdentity(clientName, profile.getId(), userName, claims);
	}

	private String getUserName(UserProfile profile, String clientName) {
		UserNameExtractor userNameExtractor = Pac4jConfigFactory.getInstance().getUserNameExtractor(clientName);
		return userNameExtractor.getUserName((CommonProfile) profile);
	}

	@Override
	protected void loginUser(Person person, HttpServletRequest request, HttpServletResponse response)
			throws InMaintenanceModeException {
		super.loginUser(person, request, response);
		UserProfile userProfile = getUserProfile(request, response).get();
		if (userProfile instanceof OidcProfile) {
			DisplayContext displayContext = DefaultDisplayContext.getDisplayContext(request);
			installUserTokens(new Pac4jUserTokens(displayContext, (OidcProfile) userProfile));
		}
	}

	private Optional<UserProfile> getUserProfile(HttpServletRequest request, HttpServletResponse response) {
		return profileManager(request, response).getProfile();
	}

	/**
	 * Discards the pac4j profile of the rejected login.
	 *
	 * <p>
	 * The pac4j {@link SecurityFilter} lets a request pass as soon as it finds a stored profile.
	 * Without discarding it, the next login would present the rejected identity again instead of
	 * reaching the identity provider, where another identity can be chosen.
	 * </p>
	 *
	 * @see #removeProfiles(HttpServletRequest, HttpServletResponse)
	 */
	@Override
	protected void discardRejectedAuthentication(HttpServletRequest request, HttpServletResponse response) {
		removeProfiles(request, response);
	}

	/**
	 * Removes the pac4j profiles stored for the given request.
	 *
	 * <p>
	 * The next request through the pac4j {@link SecurityFilter} then finds no profile and hands the
	 * browser to the identity provider again. The HTTP session itself is kept.
	 * </p>
	 */
	public static void removeProfiles(HttpServletRequest request, HttpServletResponse response) {
		profileManager(request, response).removeProfiles();
	}

	/**
	 * The {@link ProfileManager} giving access to the pac4j profiles stored in the HTTP session of
	 * the given request.
	 */
	private static ProfileManager profileManager(HttpServletRequest request, HttpServletResponse response) {
		Config config = Pac4jConfigFactory.getInstance().getPac4jConfig();
		WebContext context = new JEEContext(request, response);
		ProfileManager manager = config.getProfileManagerFactory().apply(context, new JEESessionStore());
		manager.setConfig(config);
		return manager;
	}

}
