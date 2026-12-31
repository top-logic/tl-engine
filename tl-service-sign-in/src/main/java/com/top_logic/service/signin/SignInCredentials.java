/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.Objects;

import com.top_logic.basic.config.annotation.Label;

/**
 * What a person's sign-in at a service sends with each request, kept encrypted by the
 * {@link ServiceSignInService}.
 *
 * <p>
 * A sign-in with a token has the token as {@link #secret()} only. A sign-in with OAuth adds
 * the refresh token, if the service issued one, the moment the access token is due for renewal,
 * and the client the tokens were issued to.
 * </p>
 *
 * <p>
 * {@link #toString()} shows no token, no password and no account.
 * </p>
 */
@Label("Sign-in credentials")
public final class SignInCredentials {

	/**
	 * Version of the {@link #encode() encoding}, the first byte of the plain text.
	 */
	private static final int FORMAT = 3;

	private final String _user;

	private final String _secret;

	private final String _refreshToken;

	private final Instant _renewAt;

	private final OAuthClientIdentity _client;

	private SignInCredentials(String user, String secret, String refreshToken, Instant renewAt, OAuthClientIdentity client) {
		if (secret == null || secret.isEmpty()) {
			throw new IllegalArgumentException("A sign-in needs a token or a password.");
		}
		_user = user;
		_secret = secret;
		_refreshToken = refreshToken;
		_renewAt = renewAt;
		_client = client;
	}

	/**
	 * The tokens of a sign-in with a token the person entered.
	 */
	public static SignInCredentials token(String token) {
		return new SignInCredentials(null, token, null, null, null);
	}

	/**
	 * The credentials of a sign-in with a password.
	 *
	 * @param user
	 *        See {@link #user()}.
	 */
	public static SignInCredentials password(String user, String password) {
		return new SignInCredentials(user, password, null, null, null);
	}

	/**
	 * The tokens of a sign-in with OAuth, see {@link #refreshToken()}, {@link #renewAt()} and
	 * {@link #client()}.
	 */
	static SignInCredentials oauth(String secret, String refreshToken, Instant renewAt,
			OAuthClientIdentity client) {
		return new SignInCredentials(null, secret, refreshToken, renewAt, client);
	}

	/**
	 * These credentials for the given {@link #user()}.
	 */
	SignInCredentials withUser(String user) {
		return new SignInCredentials(user, _secret, _refreshToken, _renewAt, _client);
	}

	/**
	 * The account the person signs in with at the service, see {@link SignInAccount#user()}.
	 *
	 * @return <code>null</code> for a service without {@link PersonalService#multipleAccounts() several
	 *         accounts}.
	 */
	public String user() {
		return _user;
	}

	/**
	 * What proves to the service that it is the person: the token or the password the person entered,
	 * or the OAuth access token.
	 */
	public String secret() {
		return _secret;
	}

	/**
	 * The OAuth refresh token, or <code>null</code> if the service issued none.
	 */
	String refreshToken() {
		return _refreshToken;
	}

	/**
	 * When the {@link #secret()} is due for renewal, or <code>null</code> if it is used until
	 * the service rejects it.
	 */
	Instant renewAt() {
		return _renewAt;
	}

	/**
	 * The client to which the tokens were issued, <code>null</code> for a token the person entered.
	 */
	OAuthClientIdentity client() {
		return _client;
	}

	/**
	 * The plain text to encrypt.
	 */
	byte[] encode() {
		ByteArrayOutputStream buffer = new ByteArrayOutputStream();
		try (DataOutputStream out = new DataOutputStream(buffer)) {
			out.writeByte(FORMAT);
			writeOptional(out, _user);
			writeString(out, _secret);
			out.writeBoolean(_refreshToken != null);
			if (_refreshToken != null) {
				writeString(out, _refreshToken);
			}
			out.writeBoolean(_renewAt != null);
			if (_renewAt != null) {
				out.writeLong(_renewAt.getEpochSecond());
				out.writeInt(_renewAt.getNano());
			}
			out.writeBoolean(_client != null);
			if (_client != null) {
				writeString(out, _client.issuer());
				writeString(out, _client.clientId());
				writeOptional(out, _client.clientSecret());
				writeOptional(out, _client.authMethod());
			}
		} catch (IOException ex) {
			throw new AssertionError("Writing to memory does not fail.", ex);
		}
		return buffer.toByteArray();
	}

	/**
	 * Reads the tokens from a decrypted plain text written by {@link #encode()}.
	 *
	 * @throws IOException
	 *         If the plain text is no encoding of this format. The message contains no part of it.
	 */
	static SignInCredentials decode(byte[] plainText) throws IOException {
		try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(plainText))) {
			int format = in.readUnsignedByte();
			if (format != FORMAT) {
				throw new IOException("Unknown format " + format + ".");
			}
			String user = readOptional(in);
			String secret = readString(in);
			String refreshToken = in.readBoolean() ? readString(in) : null;
			Instant renewAt = in.readBoolean() ? Instant.ofEpochSecond(in.readLong(), in.readInt()) : null;
			OAuthClientIdentity client = in.readBoolean()
				? new OAuthClientIdentity(readString(in), readString(in), readOptional(in), readOptional(in))
				: null;
			if (in.available() > 0) {
				throw new IOException("Unexpected data after the tokens.");
			}
			return new SignInCredentials(user, secret, refreshToken, renewAt, client);
		} catch (IllegalArgumentException | DateTimeException | ArithmeticException ex) {
			throw new IOException("Invalid encoding of the tokens.");
		}
	}

	private static void writeString(DataOutputStream out, String value) throws IOException {
		byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
		out.writeInt(bytes.length);
		out.write(bytes);
	}

	private static void writeOptional(DataOutputStream out, String value) throws IOException {
		out.writeBoolean(value != null);
		if (value != null) {
			writeString(out, value);
		}
	}

	private static String readOptional(DataInputStream in) throws IOException {
		return in.readBoolean() ? readString(in) : null;
	}

	private static String readString(DataInputStream in) throws IOException {
		int length = in.readInt();
		if (length < 0 || length > in.available()) {
			throw new IOException("Invalid length.");
		}
		byte[] bytes = new byte[length];
		in.readFully(bytes);
		return new String(bytes, StandardCharsets.UTF_8);
	}

	@Override
	public boolean equals(Object obj) {
		return obj instanceof SignInCredentials other
			&& Objects.equals(_user, other._user)
			&& _secret.equals(other._secret)
			&& Objects.equals(_refreshToken, other._refreshToken)
			&& Objects.equals(_renewAt, other._renewAt)
			&& Objects.equals(_client, other._client);
	}

	@Override
	public int hashCode() {
		return Objects.hash(_user, _secret, _refreshToken, _renewAt, _client);
	}

	@Override
	public String toString() {
		// Keeps the secrets out of anything that prints this object.
		return "SignInCredentials[refreshToken=" + (_refreshToken != null) + ", renewAt=" + _renewAt + "]";
	}

}
