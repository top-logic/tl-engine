/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

import com.nimbusds.oauth2.sdk.OAuth2Error;
import com.nimbusds.oauth2.sdk.RefreshTokenGrant;
import com.nimbusds.oauth2.sdk.token.RefreshToken;

import com.top_logic.ai.core.agent.RunCancellationBinding;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Logger;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.RequestAuthentication;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.credential.oauth.AuthorizationCodeLogin;
import com.top_logic.credential.oauth.IssuedToken;
import com.top_logic.credential.oauth.OAuthClient;
import com.top_logic.credential.oauth.OAuthClientConfig;
import com.top_logic.credential.oauth.OAuthErrorException;
import com.top_logic.credential.oauth.TokenCache;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * Sign-in at the page of the service with OAuth 2.0: the authorization code grant with PKCE.
 *
 * <p>
 * The person signs in at the authorization server of the service in a window of its own and
 * agrees there. The application then holds an access token and a refresh token of the person.
 * Each request to the MCP server carries the access token as bearer token. The application renews
 * it with the refresh token shortly before it expires, and after the server rejected it (HTTP
 * 401). A renewal that the authorization server refuses (<code>invalid_grant</code>) removes the
 * sign-in: the person signs in anew. A renewal changes the stored sign-in only if it is still the
 * one the renewal started from: a new sign-in of the person, or a renewal on another node,
 * meanwhile stays and is used.
 * </p>
 *
 * <p>
 * The endpoints come from the metadata of the {@link Config#getIssuer() issuer}. Without
 * <code>client-authentication</code> the application is a public client, which PKCE alone
 * protects. The administrator registers the application at the service as OAuth application with
 * the redirect URI <code>&lt;address&gt;&lt;context path&gt;/mcp-sign-in/callback</code>, e.g.
 * <code>https://apps.example.com/my-app/mcp-sign-in/callback</code>. The address is the
 * configured public address of the application (alias <code>%HOST%</code>, variable
 * <code>tl_host</code>), else scheme, host and port of the request that starts the sign-in. Behind
 * a reverse proxy that does not forward these, <code>tl_host</code> must be set.
 * </p>
 *
 * <pre>
 * &lt;transport class="com.top_logic.ai.core.mcp.HttpMcpTransport" url="https://git.example.com/mcp"&gt;
 *   &lt;sign-in class="com.top_logic.ai.core.mcp.OAuthSignIn"
 *     client-id="..."
 *     description="Issues, pull requests and repositories on git.example.com"
 *     issuer="https://git.example.com/"
 *     scope="read:issue read:repository"
 *   &gt;
 *     &lt;client-authentication class="com.top_logic.credential.oauth.ClientSecretAuthentication"&gt;
 *       &lt;secret name="tl_gitea_oauth_client_secret"/&gt;
 *     &lt;/client-authentication&gt;
 *   &lt;/sign-in&gt;
 * &lt;/transport&gt;
 * </pre>
 *
 * @see McpServerRegistry#startOAuthSignIn(Person, String, java.util.function.Consumer)
 * @see McpSignInServlet
 */
@InApp
@Label("Sign-in with OAuth")
public class OAuthSignIn extends SignIn<OAuthSignIn.Config<?>> {

	/**
	 * Configuration options for {@link OAuthSignIn}.
	 */
	public interface Config<I extends OAuthSignIn> extends SignIn.Config<I>, OAuthClientConfig {

		/**
		 * Identifier (URL) of the authorization server of the service, e.g.
		 * <code>https://git.example.com/</code>.
		 *
		 * <p>
		 * The endpoints of the server come from its metadata (RFC 8414, else OIDC
		 * Discovery).
		 * </p>
		 */
		@Override
		@Name(ISSUER)
		@Mandatory
		String getIssuer();

	}

	/**
	 * Time that a renewal waits for the authorization server beyond its configured timeouts.
	 */
	private static final Duration RENEWAL_WAIT_MARGIN = Duration.ofSeconds(5);

	private final OAuthClient _client;

	/** The renewals that run now, at most one per person and server. */
	private final ConcurrentHashMap<RenewalKey, FutureTask<String>> _renewals = new ConcurrentHashMap<>();

	/**
	 * Creates an {@link OAuthSignIn} from configuration.
	 */
	@CalledByReflection
	public OAuthSignIn(InstantiationContext context, Config<?> config) {
		super(context, config);
		_client = new OAuthClient(context, config);
	}

	@Override
	public McpSignInMethod getMethod() {
		return McpSignInMethod.OAUTH;
	}

	@Override
	String issuer() {
		return getConfig().getIssuer();
	}

	/**
	 * Starts the sign-in of a person at the given server.
	 *
	 * @param server
	 *        The server, whose address is the resource of the token.
	 * @param redirectUri
	 *        The address of the {@link McpSignInServlet} to which the authorization server sends
	 *        the browser back.
	 * @return The login, with the address the browser of the person opens.
	 * @throws I18NRuntimeException
	 *         If the metadata of the authorization server cannot be read.
	 */
	AuthorizationCodeLogin startLogin(McpUserContextServer server, URI redirectUri) {
		return AuthorizationCodeLogin.start(_client, redirectUri, server.resource());
	}

	/**
	 * Completes a login when the authorization server sent the browser back.
	 *
	 * @param login
	 *        The login that {@link #startLogin(McpUserContextServer, URI)} started.
	 * @param code
	 *        The parameter <code>code</code> of the response.
	 * @param issuer
	 *        The parameter <code>iss</code> of the response, <code>null</code> if it has none.
	 * @return The tokens to store as the sign-in of the person.
	 * @throws I18NRuntimeException
	 *         If the issuer of the response is not the one of the server, or the authorization
	 *         server refuses the code.
	 *
	 * @see AuthorizationCodeLogin#complete(String, String)
	 */
	McpSignInTokens completeLogin(AuthorizationCodeLogin login, String code, String issuer) {
		return tokensOf(login.complete(code, issuer), null);
	}

	/**
	 * What the application stores of an issued token.
	 *
	 * <p>
	 * The token is due for renewal at the time the token cache of an {@link OAuthClient} would
	 * renew it: the configured renewal margin before it expires, at most half of its lifetime. A
	 * token whose lifetime the server did not say counts as living the configured default
	 * lifetime.
	 * </p>
	 *
	 * @param issued
	 *        The token the authorization server issued.
	 * @param previousRefreshToken
	 *        The refresh token used to obtain it, which stays valid when the server issued no new
	 *        one; <code>null</code> for none.
	 */
	private McpSignInTokens tokensOf(IssuedToken issued, String previousRefreshToken) {
		RefreshToken refreshToken = issued.getRefreshToken();
		Instant renewAt = Instant.ofEpochMilli(TokenCache.renewalTime(issued, getConfig().getRenewalMargin(),
			getConfig().getDefaultTokenLifetime()));
		return McpSignInTokens.oauth(issued.getAccessToken().getValue(),
			refreshToken != null ? refreshToken.getValue() : previousRefreshToken, renewAt);
	}

	/**
	 * The credentials of the requests of the given person to the given server: the access token of
	 * the sign-in, renewed when it is about to expire and after the server rejected it.
	 */
	@Override
	CredentialProvider credentials(Person person, McpUserContextServer server) {
		return new Credentials(person, server);
	}

	/**
	 * The access token to send for the given person to the given server.
	 *
	 * @param rejected
	 *        The access token the server rejected last (HTTP 401), <code>null</code> if none.
	 * @throws McpSignInRequiredException
	 *         If the person has no usable sign-in, or the authorization server refused to renew
	 *         it.
	 */
	private String accessToken(Person person, McpUserContextServer server, String rejected) {
		McpSignInTokens tokens = storedTokens(person, server.signInTarget());
		if (rejected == null && !isDue(tokens)) {
			return tokens.accessToken();
		}
		return renew(person, server, rejected);
	}

	/**
	 * Whether the access token is due for renewal.
	 */
	private static boolean isDue(McpSignInTokens tokens) {
		Instant renewAt = tokens.renewAt();
		return renewAt != null && !Instant.now().isBefore(renewAt);
	}

	/**
	 * Renews the access token, or joins the renewal for the same person and server that runs
	 * already.
	 *
	 * <p>
	 * The renewal runs on a thread of its own without the context of the caller. A run reads the
	 * database as it was at the start of its turn, and it commits only at the end of the turn. Its
	 * own thread would thus miss the tokens that another thread renewed meanwhile, and the refresh
	 * token it renewed would not count before the turn commits. With a refresh token that the
	 * authorization server replaces on each use, either of both ends the sign-in. The thread of the
	 * renewal reads the newest tokens and stores the new ones at once, also when the caller stops
	 * waiting.
	 * </p>
	 *
	 * <p>
	 * Only one renewal per person and server runs on this node. Nodes of a cluster renew on their
	 * own: the store keeps the newer tokens when two renewals overlap, see
	 * {@link McpSignInService#replaceTokens(Person, McpSignInTarget, McpSignInTokens, McpSignInTokens)}.
	 * An authorization server that revokes all tokens of a sign-in when a used refresh token comes
	 * again still ends the sign-in then.
	 * </p>
	 *
	 * <p>
	 * A call that joins a running renewal may get back the token the server has just rejected: the
	 * renewal started before the rejection, e.g. for a token that was due, and found the stored
	 * tokens unchanged or kept newer ones. Then the call waits for a renewal of the rejected token.
	 * </p>
	 */
	private String renew(Person person, McpUserContextServer server, String rejected) {
		String token = awaitRenewal(person, server, rejected);
		if (rejected != null && rejected.equals(token)) {
			token = awaitRenewal(person, server, rejected);
		}
		return token;
	}

	/**
	 * Starts a renewal for the given rejected token, or joins the one that runs already, and waits
	 * for its token.
	 */
	private String awaitRenewal(Person person, McpUserContextServer server, String rejected) {
		RenewalKey key = new RenewalKey(person.tId(), server.name());
		FutureTask<String> task = new FutureTask<>(
			() -> ThreadContext.inSystemContext(OAuthSignIn.class, () -> renewNow(person, server, rejected)));
		FutureTask<String> running = _renewals.putIfAbsent(key, task);
		if (running == null) {
			running = task;
			Thread thread = new Thread(() -> {
				try {
					task.run();
				} finally {
					_renewals.remove(key, task);
				}
			}, "mcp-oauth-renewal");
			thread.setDaemon(true);
			thread.start();
		}
		long timeout = getConfig().getConnectTimeout() + getConfig().getRequestTimeout()
			+ RENEWAL_WAIT_MARGIN.toMillis();
		try {
			return RunCancellationBinding.await(running, timeout, TimeUnit.MILLISECONDS);
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new CancellationException(
				"The renewal of the sign-in at MCP server '" + server.name() + "' was interrupted.");
		} catch (TimeoutException ex) {
			throw new I18NRuntimeException(I18NConstants.ERROR_RENEWAL_TIMEOUT__SERVER.fill(server.name()));
		} catch (ExecutionException ex) {
			if (ex.getCause() instanceof RuntimeException failure) {
				throw failure;
			}
			if (ex.getCause() instanceof Error error) {
				throw error;
			}
			throw new IllegalStateException(ex.getCause());
		}
	}

	/**
	 * Renews the access token with the refresh token, unless another connection of the person did
	 * so meanwhile.
	 *
	 * <p>
	 * The authorization server answers after a while. Meanwhile the person may sign in anew, or
	 * another node renews the tokens. Then the newer tokens stay and are used: the renewed ones are
	 * not stored, and a refusal of the old refresh token removes nothing.
	 * </p>
	 */
	private String renewNow(Person person, McpUserContextServer server, String rejected) {
		String name = server.name();
		McpSignInTarget target = server.signInTarget();
		McpSignInTokens tokens = storedTokens(person, target);
		// The rejected token counts only while it is the stored one: else another connection of the
		// person renewed it meanwhile.
		boolean isRejected = rejected != null && rejected.equals(tokens.accessToken());
		if (!isRejected && !isDue(tokens)) {
			return tokens.accessToken();
		}
		String refreshToken = tokens.refreshToken();
		if (refreshToken == null) {
			if (!isRejected) {
				// Nothing to renew it with: the token is used until the server rejects it.
				return tokens.accessToken();
			}
			throw new McpSignInRequiredException(name, true);
		}
		IssuedToken issued;
		try {
			issued = _client.requestToken(new RefreshTokenGrant(new RefreshToken(refreshToken)), null,
				server.resource());
		} catch (OAuthErrorException ex) {
			if (!OAuth2Error.INVALID_GRANT.getCode().equals(ex.getError())) {
				throw ex;
			}
			// The authorization server no longer accepts the refresh token, e.g. because the person
			// revoked the access at the service. The sign-in is of no use any more.
			McpSignInTokens newer = McpSignInService.getInstance().remove(person, target, tokens);
			if (newer != null) {
				Logger.info("The authorization server of MCP server '" + name + "' refused an old refresh token of '"
					+ person.getName() + "', the newer sign-in stays.", OAuthSignIn.class);
				return newer.accessToken();
			}
			Logger.info("The authorization server of MCP server '" + name + "' refused to renew the sign-in of '"
				+ person.getName() + "', the sign-in is removed.", OAuthSignIn.class);
			throw new McpSignInRequiredException(name, true);
		}
		McpSignInTokens renewed = tokensOf(issued, refreshToken);
		McpSignInTokens stored = McpSignInService.getInstance().replaceTokens(person, target, tokens, renewed);
		if (stored == null) {
			// The person removed the sign-in meanwhile.
			throw new McpSignInRequiredException(name, false);
		}
		if (stored.equals(renewed)) {
			Logger.info("Renewed the sign-in of '" + person.getName() + "' at MCP server '" + name + "'.",
				OAuthSignIn.class);
		}
		return stored.accessToken();
	}

	/**
	 * Identifies the renewal of the sign-in of one person at one server.
	 */
	private record RenewalKey(ObjectKey person, String server) {
		// Key only.
	}

	/**
	 * The credentials of one connection of a person to a server.
	 *
	 * <p>
	 * Remembers the access token it added last, so that after a rejection it asks for a token
	 * other than this one. The rejected token is kept until a request got another one: several
	 * calls of the person may share the connection, and each of them that met the rejection must
	 * ask for the renewed token, not only the first one to repeat its request.
	 * </p>
	 */
	private final class Credentials implements CredentialProvider {

		private final Person _person;

		private final McpUserContextServer _server;

		private final AtomicReference<String> _sent = new AtomicReference<>();

		private final AtomicReference<String> _rejected = new AtomicReference<>();

		Credentials(Person person, McpUserContextServer server) {
			_person = person;
			_server = server;
		}

		@Override
		public void authenticate(RequestAuthentication request) {
			String rejected = _rejected.get();
			String token = accessToken(_person, _server, rejected);
			if (rejected != null) {
				// A renewal for the rejected token answers another one, see renew(...).
				_rejected.compareAndSet(rejected, null);
			}
			_sent.set(token);
			request.setHeader(CredentialProvider.AUTHORIZATION, CredentialProvider.BEARER + " " + token);
		}

		@Override
		public void invalidate() {
			_rejected.set(_sent.get());
		}

		@Override
		public String toString() {
			// Without the name of the person, which needs the knowledge base.
			return "OAuth sign-in at MCP server '" + _server.name() + "'";
		}

	}

}
