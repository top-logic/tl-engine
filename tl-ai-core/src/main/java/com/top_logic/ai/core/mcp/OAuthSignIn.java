/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

import com.nimbusds.oauth2.sdk.GrantType;
import com.nimbusds.oauth2.sdk.OAuth2Error;
import com.nimbusds.oauth2.sdk.ParseException;
import com.nimbusds.oauth2.sdk.RefreshTokenGrant;
import com.nimbusds.oauth2.sdk.ResponseType;
import com.nimbusds.oauth2.sdk.as.AuthorizationServerMetadata;
import com.nimbusds.oauth2.sdk.auth.ClientAuthenticationMethod;
import com.nimbusds.oauth2.sdk.auth.ClientSecretBasic;
import com.nimbusds.oauth2.sdk.auth.ClientSecretPost;
import com.nimbusds.oauth2.sdk.auth.Secret;
import com.nimbusds.oauth2.sdk.client.ClientInformation;
import com.nimbusds.oauth2.sdk.client.ClientMetadata;
import com.nimbusds.oauth2.sdk.client.ClientRegistrationRequest;
import com.nimbusds.oauth2.sdk.token.RefreshToken;

import com.top_logic.ai.core.agent.RunCancellationBinding;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Logger;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.MapBinding;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.RequestAuthentication;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.credential.oauth.AuthorizationCodeLogin;
import com.top_logic.credential.oauth.ClientAuthentication;
import com.top_logic.credential.oauth.IssuedToken;
import com.top_logic.credential.oauth.OAuthClient;
import com.top_logic.credential.oauth.OAuthClientConfig;
import com.top_logic.credential.oauth.OAuthErrorException;
import com.top_logic.credential.oauth.OAuthServer;
import com.top_logic.credential.oauth.TokenCache;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.util.Resources;

/**
 * Sign-in at the page of the service with OAuth 2.0: the authorization code grant with PKCE.
 *
 * <p>
 * The person signs in at the authorization server of the service in a window of its own and
 * agrees there. The application then holds an access token and a refresh token of the person.
 * Each request to the MCP server carries the access token as bearer token. The application renews
 * it with the refresh token shortly before it expires, and after the server rejected it (HTTP
 * 401). A renewal that the authorization server refuses (<code>invalid_grant</code>,
 * <code>invalid_client</code>) removes the sign-in: the person signs in anew. A renewal changes the
 * stored sign-in only if it is still the one the renewal started from: a new sign-in of the person,
 * or a renewal on another node, meanwhile stays and is used.
 * </p>
 *
 * <p>
 * Nothing needs to be configured for a server that follows the authorization of MCP:
 * </p>
 * <ul>
 * <li>The authorization server and the scope come from the metadata of the server as protected
 * resource (RFC 9728), see {@link McpAuthorizationDiscovery}. {@link Config#getIssuer()} and
 * {@link Config#getScope()} replace them.</li>
 * <li>The client is the configured {@link Config#getClientId()}. Without one, the application
 * names itself with its client metadata document at
 * <code>&lt;address&gt;&lt;context path&gt;/mcp-sign-in/client</code>, if the authorization server
 * accepts such documents and the address is https. Otherwise it registers itself at the
 * authorization server (RFC 7591). Without any of these, the sign-in fails with a request to
 * configure a client ID.</li>
 * </ul>
 *
 * <p>
 * A configured client is registered at the service with the redirect URI
 * <code>&lt;address&gt;&lt;context path&gt;/mcp-sign-in/callback</code>, e.g.
 * <code>https://apps.example.com/my-app/mcp-sign-in/callback</code>. Without
 * <code>client-authentication</code> it is a public client, which PKCE alone protects. The address
 * is the configured public address of the application (alias <code>%HOST%</code>, variable
 * <code>tl_host</code>), else scheme, host and port of the request that starts the sign-in. Behind
 * a reverse proxy that does not forward these, <code>tl_host</code> must be set.
 * </p>
 *
 * <pre>
 * &lt;transport url="https://git.example.com/mcp"&gt;
 *   &lt;sign-in class="com.top_logic.ai.core.mcp.OAuthSignIn"
 *     client-id="..."
 *     issuer="https://git.example.com/"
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
	@DisplayOrder({ Config.LABEL, Config.DESCRIPTION, Config.HINT, Config.ISSUER, Config.SCOPE, Config.CLIENT_ID,
		Config.CLIENT_AUTHENTICATION, Config.AUTHORIZATION_PARAMETERS })
	public interface Config<I extends OAuthSignIn> extends SignIn.Config<I> {

		/** Configuration property name for {@link #getClientId()}. */
		String CLIENT_ID = OAuthClientConfig.CLIENT_ID;

		/** Configuration property name for {@link #getClientAuthentication()}. */
		String CLIENT_AUTHENTICATION = OAuthClientConfig.CLIENT_AUTHENTICATION;

		/** Configuration property name for {@link #getScope()}. */
		String SCOPE = OAuthClientConfig.SCOPE;

		/** Configuration property name for {@link #getIssuer()}. */
		String ISSUER = OAuthClientConfig.ISSUER;

		/** Configuration property name for {@link #getAuthorizationParameters()}. */
		String AUTHORIZATION_PARAMETERS = OAuthClientConfig.AUTHORIZATION_PARAMETERS;

		/**
		 * The client ID under which the application is registered at the authorization server of
		 * the service.
		 *
		 * <p>
		 * Needed only for an authorization server at which the application cannot register itself:
		 * one that accepts neither client metadata documents nor dynamic client registration.
		 * </p>
		 */
		@Name(CLIENT_ID)
		@Nullable
		String getClientId();

		/**
		 * How the application authenticates as the client of {@link #getClientId()} at the token
		 * endpoint, e.g. with a client secret.
		 *
		 * <p>
		 * Without it, the client is a public client, which PKCE alone protects. With it but without
		 * a client ID, the sign-in counts as not set up: the application leaves the server out.
		 * </p>
		 */
		@Name(CLIENT_AUTHENTICATION)
		@Nullable
		PolymorphicConfiguration<? extends ClientAuthentication> getClientAuthentication();

		/**
		 * The scope the sign-in asks for, e.g. <code>read:issue read:repository</code>.
		 *
		 * <p>
		 * Without it, the scope the server names in its metadata.
		 * </p>
		 */
		@Name(SCOPE)
		@Nullable
		String getScope();

		/**
		 * Identifier (URL) of the authorization server of the service, e.g.
		 * <code>https://git.example.com/</code>.
		 *
		 * <p>
		 * Needed only for a server that does not name its authorization server in its metadata. The
		 * endpoints of the authorization server come from its own metadata (RFC 8414, else OIDC
		 * Discovery).
		 * </p>
		 */
		@Name(ISSUER)
		@Nullable
		String getIssuer();

		/**
		 * Additional parameters of the address of the sign-in page of the service.
		 *
		 * <p>
		 * Some services need them for a sign-in that lasts, e.g. <code>access_type=offline</code> and
		 * <code>prompt=consent</code> at Google. Parameters that the sign-in sets itself, e.g.
		 * <code>scope</code> and <code>state</code>, are not allowed here.
		 * </p>
		 */
		@Name(AUTHORIZATION_PARAMETERS)
		@MapBinding(tag = "parameter", key = "name", attribute = "value")
		Map<String, String> getAuthorizationParameters();

	}

	/**
	 * Configuration of the OAuth clients that an {@link OAuthSignIn} builds at runtime.
	 */
	public interface ClientConfig extends OAuthClientConfig {
		// Concrete configuration type of the abstract client configuration.
	}

	/**
	 * Whether an authorization server accepts the URL of a client metadata document as client ID.
	 */
	static final String CLIENT_ID_METADATA_DOCUMENT_SUPPORTED = "client_id_metadata_document_supported";

	/**
	 * How long a renewal waits for the authorization server: its connect and request timeout and
	 * some margin.
	 */
	private static final Duration RENEWAL_TIMEOUT = Duration.ofSeconds(45);

	/** The time before the expiry of an access token at which it is renewed, at most. */
	private static final long RENEWAL_MARGIN = Duration.ofSeconds(30).toMillis();

	/** The lifetime of an access token whose lifetime the authorization server did not say. */
	private static final long DEFAULT_TOKEN_LIFETIME = Duration.ofMinutes(5).toMillis();

	/** Instantiates the clients built at runtime, which have no configuration file to report to. */
	private static final InstantiationContext RUNTIME = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY;

	/**
	 * What the server named for its sign-in.
	 *
	 * @param issuer
	 *        The authorization server, <code>null</code> if the server names none and none is
	 *        configured.
	 * @param scope
	 *        The scope to ask for, <code>null</code> for none.
	 * @param refused
	 *        Whether the server refused a request without sign-in, also assumed when the server
	 *        was not asked.
	 */
	record Authorization(String issuer, String scope, boolean refused) {
		// Pure data.
	}

	/**
	 * A login that waits for the browser to return.
	 *
	 * @param login
	 *        The login at the authorization server.
	 * @param client
	 *        The client the login runs for, which the tokens are issued to.
	 */
	record Login(AuthorizationCodeLogin login, OAuthClientIdentity client) {

		@Override
		public String toString() {
			// Without the state of the login.
			return "Login[" + client + "]";
		}
	}

	private record ClientKey(OAuthClientIdentity identity, String scope) {
		// Key only.
	}

	private final ClientAuthentication _configuredAuthentication;

	/** What the server named for its sign-in, once it answered. */
	private volatile Authorization _authorization;

	/** The authorization servers by issuer, which keep their metadata. */
	private final ConcurrentHashMap<String, OAuthServer> _servers = new ConcurrentHashMap<>();

	/**
	 * The clients the application registered at an authorization server, by issuer and redirect
	 * URI. Kept until the application stops: a sign-in keeps its client with its tokens.
	 */
	private final ConcurrentHashMap<String, OAuthClientIdentity> _registrations = new ConcurrentHashMap<>();

	private final ConcurrentHashMap<ClientKey, OAuthClient> _clients = new ConcurrentHashMap<>();

	/** The renewals that run now, at most one per person and server. */
	private final ConcurrentHashMap<RenewalKey, FutureTask<String>> _renewals = new ConcurrentHashMap<>();

	/**
	 * Creates an {@link OAuthSignIn} from configuration.
	 */
	@CalledByReflection
	public OAuthSignIn(InstantiationContext context, Config<?> config) {
		super(context, config);
		_configuredAuthentication = context.getInstance(config.getClientAuthentication());
		AuthorizationCodeLogin.checkParameters(context, config.getAuthorizationParameters());
	}

	/**
	 * Whether a client is configured, or the application may find one itself. A client that
	 * authenticates but has no {@link Config#getClientId() client ID} is not set up, e.g. because the
	 * variable with its ID has no value.
	 */
	@Override
	boolean isSetUp() {
		return getConfig().getClientAuthentication() == null || getConfig().getClientId() != null;
	}

	@Override
	public McpSignInMethod getMethod() {
		return McpSignInMethod.OAUTH;
	}

	/**
	 * What the given server names for its sign-in, with the configured issuer and scope in place
	 * of what it names.
	 *
	 * <p>
	 * The server is asked once, when the configuration does not say both. A server that cannot be
	 * reached is asked again next time.
	 * </p>
	 *
	 * @throws I18NRuntimeException
	 *         If the server must be asked and cannot be reached.
	 */
	Authorization authorization(McpUserContextServer server) {
		Authorization result = _authorization;
		if (result != null) {
			return result;
		}
		String issuer = getConfig().getIssuer();
		String scope = getConfig().getScope();
		boolean refused = true;
		if (issuer == null || scope == null) {
			McpAuthorizationDiscovery.Result discovered;
			try {
				discovered = server.discoverAuthorization();
			} catch (IOException ex) {
				if (issuer == null) {
					Logger.warn("Cannot ask MCP server '" + server.name() + "' which sign-in it expects.",
						ex, OAuthSignIn.class);
					throw new I18NRuntimeException(
						I18NConstants.ERROR_SIGN_IN_SERVER_UNREACHABLE__SERVER.fill(server.name()), ex);
				}
				// The configured issuer suffices; the server is asked for the scope next time.
				return new Authorization(issuer, scope, true);
			}
			if (issuer == null) {
				issuer = discovered.issuer();
			}
			if (scope == null) {
				scope = discovered.scope();
			}
			refused = discovered.refused();
		}
		result = new Authorization(issuer, scope, refused);
		_authorization = result;
		return result;
	}

	/**
	 * Starts the sign-in of a person at the given server.
	 *
	 * @param server
	 *        The server, whose address is the resource of the token.
	 * @param redirectUri
	 *        The address of the {@link McpSignInServlet} to which the authorization server sends
	 *        the browser back.
	 * @param clientDocument
	 *        The address of the client metadata document of the application, see
	 *        {@link McpSignInServlet#CLIENT_PATH}.
	 * @return The login, with the address the browser of the person opens.
	 * @throws I18NRuntimeException
	 *         If the server names no authorization server, the metadata of the authorization
	 *         server cannot be read, or the application has no client there.
	 */
	Login startLogin(McpUserContextServer server, URI redirectUri, URI clientDocument) {
		Authorization authorization = authorization(server);
		if (authorization.issuer() == null) {
			throw new I18NRuntimeException(I18NConstants.ERROR_NO_AUTHORIZATION_SERVER__SERVER.fill(server.name()));
		}
		OAuthClientIdentity identity = clientIdentity(server, authorization.issuer(), redirectUri, clientDocument);
		OAuthClient client = client(identity, authorization.scope());
		return new Login(AuthorizationCodeLogin.start(client, redirectUri, server.resource()), identity);
	}

	/**
	 * The client the application signs in with at the given authorization server.
	 */
	private OAuthClientIdentity clientIdentity(McpUserContextServer server, String issuer, URI redirectUri,
			URI clientDocument) {
		String clientId = getConfig().getClientId();
		if (clientId != null) {
			return new OAuthClientIdentity(issuer, clientId, null, null);
		}
		AuthorizationServerMetadata metadata = server(issuer).getMetadata();
		if (Boolean.TRUE.equals(metadata.getCustomParameter(CLIENT_ID_METADATA_DOCUMENT_SUPPORTED))
			&& "https".equalsIgnoreCase(clientDocument.getScheme())) {
			return new OAuthClientIdentity(issuer, clientDocument.toString(), null, null);
		}
		URI registrationEndpoint = metadata.getRegistrationEndpointURI();
		if (registrationEndpoint == null) {
			throw new I18NRuntimeException(
				I18NConstants.ERROR_NO_OAUTH_CLIENT__SERVER_ISSUER.fill(server.name(), issuer));
		}
		String key = issuer + " " + redirectUri;
		OAuthClientIdentity registered = _registrations.get(key);
		if (registered == null) {
			registered = register(server(issuer), issuer, registrationEndpoint, redirectUri);
			OAuthClientIdentity concurrent = _registrations.putIfAbsent(key, registered);
			if (concurrent != null) {
				registered = concurrent;
			}
		}
		return registered;
	}

	/**
	 * The name of the application as OAuth client, in the default language: the authorization
	 * server shows it on its consent page.
	 */
	static String clientName() {
		return Resources.getInstance(Resources.getDefaultLocale())
			.getString(com.top_logic.layout.I18NConstants.APPLICATION_TITLE);
	}

	/**
	 * Registers the application as client at the given authorization server (RFC 7591).
	 */
	private static OAuthClientIdentity register(OAuthServer server, String issuer, URI endpoint, URI redirectUri) {
		ClientMetadata metadata = new ClientMetadata();
		metadata.setName(clientName());
		metadata.setRedirectionURI(redirectUri);
		metadata.setGrantTypes(Set.of(GrantType.AUTHORIZATION_CODE, GrantType.REFRESH_TOKEN));
		metadata.setResponseTypes(Set.of(ResponseType.CODE));
		metadata.setTokenEndpointAuthMethod(ClientAuthenticationMethod.NONE);
		ClientInformation information;
		try {
			information = ClientInformation.parse(
				server.post(new ClientRegistrationRequest(endpoint, metadata, null).toHTTPRequest()));
		} catch (ParseException ex) {
			throw new I18NRuntimeException(
				com.top_logic.credential.oauth.I18NConstants.ERROR_MALFORMED_RESPONSE__URL.fill(endpoint.toString()));
		}
		Secret secret = information.getSecret();
		String method = null;
		if (secret != null) {
			ClientAuthenticationMethod announced = information.getMetadata().getTokenEndpointAuthMethod();
			method = announced == null || ClientAuthenticationMethod.NONE.equals(announced)
				? ClientAuthenticationMethod.CLIENT_SECRET_BASIC.getValue()
				: announced.getValue();
		}
		Logger.info("Registered the application as OAuth client at '" + issuer + "'.", OAuthSignIn.class);
		return new OAuthClientIdentity(issuer, information.getID().getValue(),
			secret == null ? null : secret.getValue(), method);
	}

	private OAuthServer server(String issuer) {
		return _servers.computeIfAbsent(issuer, key -> {
			ClientConfig config = TypedConfiguration.newConfigItem(ClientConfig.class);
			config.setIssuer(key);
			return new OAuthServer(RUNTIME, config);
		});
	}

	/**
	 * The client of the given identity, asking for the given scope at a login.
	 */
	private OAuthClient client(OAuthClientIdentity identity, String scope) {
		return _clients.computeIfAbsent(new ClientKey(identity, scope), key -> {
			ClientConfig config = TypedConfiguration.newConfigItem(ClientConfig.class);
			config.setIssuer(identity.issuer());
			config.setClientId(identity.clientId());
			config.setScope(scope);
			config.setAuthorizationParameters(getConfig().getAuthorizationParameters());
			config.setRenewalMargin(RENEWAL_MARGIN);
			config.setDefaultTokenLifetime(DEFAULT_TOKEN_LIFETIME);
			return new OAuthClient(RUNTIME, config, authentication(identity));
		});
	}

	/**
	 * How the client of the given identity authenticates at the token endpoint.
	 */
	private ClientAuthentication authentication(OAuthClientIdentity identity) {
		String secret = identity.clientSecret();
		if (secret != null) {
			boolean post = ClientAuthenticationMethod.CLIENT_SECRET_POST.getValue().equals(identity.authMethod());
			return (clientId, tokenEndpoint) -> post
				? new ClientSecretPost(clientId, new Secret(secret))
				: new ClientSecretBasic(clientId, new Secret(secret));
		}
		if (identity.clientId().equals(getConfig().getClientId())) {
			return _configuredAuthentication;
		}
		return null;
	}

	/**
	 * Completes a login when the authorization server sent the browser back.
	 *
	 * @param login
	 *        The login that {@link #startLogin(McpUserContextServer, URI, URI)} started.
	 * @param issuer
	 *        The parameter <code>iss</code> of the response, <code>null</code> if it has none.
	 * @return The tokens to store as the sign-in of the person.
	 * @throws I18NRuntimeException
	 *         If the issuer of the response is not the one of the server, or the authorization
	 *         server refuses the code.
	 *
	 * @see AuthorizationCodeLogin#complete(String, String)
	 */
	McpSignInTokens completeLogin(Login login, String code, String issuer) {
		return tokensOf(login.login().complete(code, issuer), null, login.client());
	}

	/**
	 * What the application stores of an issued token.
	 *
	 * <p>
	 * The token is due for renewal at the time the token cache of an {@link OAuthClient} would
	 * renew it: a margin before it expires, at most half of its lifetime. A token whose lifetime the
	 * server did not say counts as living five minutes.
	 * </p>
	 *
	 * @param issued
	 *        The token the authorization server issued.
	 * @param previousRefreshToken
	 *        The refresh token used to obtain it, which stays valid when the server issued no new
	 *        one; <code>null</code> for none.
	 * @param client
	 *        The client the token was issued to.
	 */
	private static McpSignInTokens tokensOf(IssuedToken issued, String previousRefreshToken,
			OAuthClientIdentity client) {
		RefreshToken refreshToken = issued.getRefreshToken();
		Instant renewAt = Instant.ofEpochMilli(TokenCache.renewalTime(issued, RENEWAL_MARGIN, DEFAULT_TOKEN_LIFETIME));
		return McpSignInTokens.oauth(issued.getAccessToken().getValue(),
			refreshToken != null ? refreshToken.getValue() : previousRefreshToken, renewAt, client);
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
	 * The renewal runs on a thread of its own without the context of the caller: a run reads the
	 * database as of the start of its turn and commits only at its end. On the thread of the run, a
	 * refresh token that the authorization server replaces on each use would end the sign-in. The
	 * thread of the renewal reads the newest tokens and stores the new ones at once, also when the
	 * caller stops waiting.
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

	/** Starts a renewal for the given rejected token, or joins the one that runs, and waits. */
	private String awaitRenewal(Person person, McpUserContextServer server, String rejected) {
		RenewalKey key = new RenewalKey(person.tId(), server.name());
		FutureTask<String> task = new FutureTask<>(
			() -> ThreadContext.inSystemContext(OAuthSignIn.class, () -> renewNow(person, server, rejected)));
		// A finished renewal counts as none. Its thread unregisters it only after the waiting calls
		// woke up, and a call that got the rejected token back must not join the same renewal again.
		FutureTask<String> running =
			_renewals.compute(key, (k, current) -> current == null || current.isDone() ? task : current);
		if (running == task) {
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
		try {
			return RunCancellationBinding.await(running, RENEWAL_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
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
	 * so meanwhile. Tokens stored while the authorization server answered stay and are used: a
	 * refusal of the old refresh token then removes nothing.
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
		OAuthClientIdentity client = tokens.client();
		if (refreshToken == null || client == null) {
			if (!isRejected) {
				// Nothing to renew it with: the token is used until the server rejects it.
				return tokens.accessToken();
			}
			throw new McpSignInRequiredException(name, true);
		}
		IssuedToken issued;
		try {
			issued = client(client, null).requestToken(new RefreshTokenGrant(new RefreshToken(refreshToken)), null,
				server.resource());
		} catch (OAuthErrorException ex) {
			if (!OAuth2Error.INVALID_GRANT.getCode().equals(ex.getError())
				&& !OAuth2Error.INVALID_CLIENT.getCode().equals(ex.getError())) {
				throw ex;
			}
			// The authorization server no longer accepts the refresh token, e.g. because the person
			// revoked the access at the service, or no longer knows the client, e.g. a registered
			// one it deleted. The sign-in is of no use any more.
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
		McpSignInTokens renewed = tokensOf(issued, refreshToken, client);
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
