/*
 * SPDX-FileCopyrightText: 2022 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.accesscontrol;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.util.Arrays;
import java.util.Base64;
import java.util.function.BiFunction;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.top_logic.basic.ArrayUtil;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.version.Version;

/**
 * Utilities for authorisation of HTTP requests.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class AuthorizationUtil {

	/** Name of the header containing the authorisation data. */
	public static final String AUTHORIZATION_HEADER_NAME = "Authorization";

	/**
	 * Prefix for the {@link #AUTHORIZATION_HEADER_NAME authorisation header} identifying
	 * <code>BasicAuth</code> authentication.
	 */
	static final String BASIC_AUTH_HEADER_PREFIX = "Basic ";

	static final String BEARER_HEADER_PREFIX = "Bearer ";

	private static final byte USERNAME_PASSWORD_SEPARATOR = (byte) ':';

	/** Name of the response header to request authentication. */
	public static final String AUTHENTICATE_RESPONSE_HEADER_NAME = "WWW-Authenticate";

	/** Character set in which the <code>BasicAuth</code> data are expected to be encoded. */
	public static final Charset UTF8 = StringServices.CHARSET_UTF_8;

	/**
	 * Fetches the login credentials from a <code>BasicAuth</code> header value.
	 * 
	 * <p>
	 * The value must be valid Base64 data containing a <code>:</code>; the first one separates the
	 * user name from the password. Blanks around the value, a missing padding, and the URL-safe
	 * alphabet are accepted.
	 * </p>
	 * 
	 * @param basicAuthHeader
	 *        Basic authentication header value.
	 * @param credentialFactory
	 *        Function creating the actual login credentials from the user name and password.
	 * @throws UnreadableCredentialsException
	 *         If no user name and password can be read from the header.
	 * 
	 * @see #isBasicAuthentiation(String)
	 * @see #createBasicAuthAuthorizationHeader(String, String)
	 */
	public static <T> T retrieveBasicAuthCredentials(String basicAuthHeader,
			BiFunction<String, char[], T> credentialFactory) throws UnreadableCredentialsException {
		String user;
		char[] password;
		byte[] userPass = decodeUserPass(basicAuthHeader.substring(BASIC_AUTH_HEADER_PREFIX.length()));
		try {
			int separatorIndex = ArrayUtil.indexOf(USERNAME_PASSWORD_SEPARATOR, userPass);
			if (separatorIndex == -1) {
				throw new UnreadableCredentialsException(
					"Expected user password has format <user>:<password>, but found no ':'.");
			}
			user = getUser(userPass, separatorIndex);
			password = getPassword(userPass, separatorIndex);
		} finally {
			// clear user and password
			Arrays.fill(userPass, (byte) 0);
		}
		return credentialFactory.apply(user, password);
	}

	private static byte[] decodeUserPass(String userPassCode) throws UnreadableCredentialsException {
		String standardAlphabet = userPassCode.strip().replace('-', '+').replace('_', '/');
		try {
			return Base64.getDecoder().decode(standardAlphabet);
		} catch (IllegalArgumentException ex) {
			// The exception is not passed on as cause, since its message quotes the data.
			throw new UnreadableCredentialsException("The user name and password are no valid Base64 data.");
		}
	}

	private static String getUser(byte[] userPass, int separatorIndex) {
		return new String(userPass, 0, separatorIndex, AuthorizationUtil.UTF8);
	}

	private static char[] getPassword(byte[] userPass, int separatorIndex) {
		int firstPassCharIndex = separatorIndex + 1;
		ByteBuffer wrapped = ByteBuffer.wrap(userPass, firstPassCharIndex, userPass.length - firstPassCharIndex);
		CharBuffer decoded = AuthorizationUtil.UTF8.decode(wrapped);
		char[] result = decoded.array();
		if (decoded.limit() < result.length) {
			// Maybe not all slots in the array are actually used.
			result = Arrays.copyOf(result, decoded.limit());
		}
		return result;
	}

	/**
	 * Whether the {@link #getAuthorizationHeader(HttpServletRequest) authorisation header} is a
	 * <code>BasicAuth</code> authentication header
	 * 
	 * <p>
	 * The name of the scheme is case-insensitive (RFC 7235, section 2.1).
	 * </p>
	 * 
	 * @param authorizationHeader
	 *        Authorisation header.
	 * 
	 * @see #getAuthorizationHeader(HttpServletRequest)
	 */
	public static boolean isBasicAuthentiation(String authorizationHeader) {
		return hasScheme(authorizationHeader, BASIC_AUTH_HEADER_PREFIX);
	}

	/**
	 * The token of a <code>Bearer</code> {@link #getAuthorizationHeader(HttpServletRequest)
	 * authorisation header}.
	 * 
	 * <p>
	 * The name of the scheme is case-insensitive (RFC 7235, section 2.1).
	 * </p>
	 * 
	 * @param authorizationHeader
	 *        Authorisation header, <code>null</code> if none was sent.
	 * @return The token without surrounding blanks, empty if the header names only the scheme.
	 *         <code>null</code> if there is no header, or one of another scheme.
	 * 
	 * @see #toBearerAuthenticationHeader(String)
	 */
	public static String getBearerToken(String authorizationHeader) {
		if (authorizationHeader == null || !hasScheme(authorizationHeader, BEARER_HEADER_PREFIX)) {
			return null;
		}
		return authorizationHeader.substring(BEARER_HEADER_PREFIX.length()).strip();
	}

	private static boolean hasScheme(String authorizationHeader, String schemePrefix) {
		return authorizationHeader.regionMatches(true, 0, schemePrefix, 0, schemePrefix.length());
	}

	/**
	 * Determines the {@link #AUTHORIZATION_HEADER_NAME authorisation header},
	 */
	public static String getAuthorizationHeader(HttpServletRequest request) {
		return request.getHeader(AUTHORIZATION_HEADER_NAME);
	}

	/**
	 * Whether an {@link #getAuthorizationHeader(HttpServletRequest) authorisation header} was sent.
	 */
	public static boolean authorizationSent(HttpServletRequest request) {
		return getAuthorizationHeader(request) != null;
	}

	/**
	 * Constructs the {@link #AUTHORIZATION_HEADER_NAME authorisation header} using
	 * <code>BasicAuth</code> authorisation.
	 * 
	 * @param user
	 *        User to authenticate.
	 * @param pwd
	 *        Password of the user to authenticate
	 * @return Value for {@link #AUTHORIZATION_HEADER_NAME authorisation header}.
	 * @see #retrieveBasicAuthCredentials(String, BiFunction)
	 */
	public static String createBasicAuthAuthorizationHeader(String user, String pwd) {
		byte[] userPass = (user + ":" + pwd).getBytes(UTF8);
		return BASIC_AUTH_HEADER_PREFIX + Base64.getEncoder().encodeToString(userPass);
	}

	/**
	 * Sets the response header that requests <code>BasicAuth</code> authentication.
	 */
	public static void setBasicAuthAuthenticationRequestHeader(HttpServletResponse response) {
		StringBuilder headerValue = new StringBuilder();
		headerValue.append(BASIC_AUTH_HEADER_PREFIX);
		appendRealm(headerValue);
		response.setHeader(AUTHENTICATE_RESPONSE_HEADER_NAME, headerValue.toString());
	}

	/**
	 * The error code of a {@link #setBearerAuthenticationRequestHeader(HttpServletResponse, String,
	 * String) bearer challenge} for an access token that is expired, revoked, malformed, or invalid
	 * for other reasons (RFC 6750, section 3.1).
	 */
	public static final String BEARER_ERROR_INVALID_TOKEN = "invalid_token";

	/**
	 * The error code of a {@link #setBearerAuthenticationRequestHeader(HttpServletResponse, String,
	 * String, String) bearer challenge} for a request that needs a scope the access token does not
	 * grant (RFC 6750, section 3.1).
	 */
	public static final String BEARER_ERROR_INSUFFICIENT_SCOPE = "insufficient_scope";

	/**
	 * Sets the response header that requests <code>Bearer</code> authentication.
	 * 
	 * @param error
	 *        Error code like {@link #BEARER_ERROR_INVALID_TOKEN}. May be <code>null</code>.
	 * @param errorDescription
	 *        Additional description of the error. May be <code>null</code>.
	 */
	public static void setBearerAuthenticationRequestHeader(HttpServletResponse response, String error,
			String errorDescription) {
		setBearerAuthenticationRequestHeader(response, error, errorDescription, null);
	}

	/**
	 * Sets the response header that requests <code>Bearer</code> authentication, naming the scope
	 * the request needs (RFC 6750, section 3).
	 * 
	 * @param error
	 *        Error code like {@link #BEARER_ERROR_INSUFFICIENT_SCOPE}. May be <code>null</code>.
	 * @param errorDescription
	 *        Additional description of the error. May be <code>null</code>.
	 * @param scope
	 *        The space-separated scopes needed to access the requested resource. May be
	 *        <code>null</code>.
	 */
	public static void setBearerAuthenticationRequestHeader(HttpServletResponse response, String error,
			String errorDescription, String scope) {
		StringBuilder headerValue = new StringBuilder();
		headerValue.append(BEARER_HEADER_PREFIX);
		appendRealm(headerValue);
		appendParameter(headerValue, "error", error);
		appendParameter(headerValue, "error_description", errorDescription);
		appendParameter(headerValue, "scope", scope);
		response.setHeader(AUTHENTICATE_RESPONSE_HEADER_NAME, headerValue.toString());
	}

	private static void appendParameter(StringBuilder headerValue, String name, String value) {
		if (!StringServices.isEmpty(value)) {
			headerValue.append(",");
			headerValue.append(name);
			headerValue.append("=\"");
			headerValue.append(value);
			headerValue.append("\"");
		}
	}

	private static void appendRealm(StringBuilder headerValue) {
		headerValue.append("realm=\"");
		headerValue.append(Version.getApplicationName());
		headerValue.append("\"");
	}

	/**
	 * Creates the value for the {@link AuthorizationUtil#AUTHORIZATION_HEADER_NAME} from the given
	 * bearer token.
	 */
	public static String toBearerAuthenticationHeader(String bearerToken) {
		return new StringBuilder()
			.append(BEARER_HEADER_PREFIX)
			.append(bearerToken)
			.toString();
	}

}
