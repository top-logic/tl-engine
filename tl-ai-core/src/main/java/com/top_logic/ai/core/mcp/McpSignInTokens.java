/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.Objects;

/**
 * What a person's sign-in at an MCP server sends with each request, kept encrypted by the
 * {@link McpSignInService}.
 *
 * <p>
 * A sign-in with a token has the token as {@link #accessToken()} only. A sign-in with OAuth adds
 * the refresh token, if the service issued one, and the moment the access token is due for
 * renewal.
 * </p>
 *
 * <p>
 * Visible in the MCP client package only, like the methods of the service that read and write
 * it. {@link #toString()} shows no token.
 * </p>
 */
final class McpSignInTokens {

	/**
	 * Version of the {@link #encode() encoding}, the first byte of the plain text.
	 */
	private static final int FORMAT = 1;

	private final String _accessToken;

	private final String _refreshToken;

	private final Instant _renewAt;

	private McpSignInTokens(String accessToken, String refreshToken, Instant renewAt) {
		if (accessToken == null || accessToken.isEmpty()) {
			throw new IllegalArgumentException("A sign-in needs a token.");
		}
		_accessToken = accessToken;
		_refreshToken = refreshToken;
		_renewAt = renewAt;
	}

	/**
	 * The tokens of a sign-in with a token the person entered.
	 */
	static McpSignInTokens token(String token) {
		return new McpSignInTokens(token, null, null);
	}

	/**
	 * The tokens of a sign-in with OAuth.
	 *
	 * @param accessToken
	 *        The access token sent with each request.
	 * @param refreshToken
	 *        The token to get a new access token with, or <code>null</code> if the service issued
	 *        none.
	 * @param renewAt
	 *        When the access token is due for renewal, shortly before it expires;
	 *        <code>null</code> to use it until the service rejects it.
	 */
	static McpSignInTokens oauth(String accessToken, String refreshToken, Instant renewAt) {
		return new McpSignInTokens(accessToken, refreshToken, renewAt);
	}

	/**
	 * The token sent with each request: the token the person entered, or the OAuth access token.
	 */
	String accessToken() {
		return _accessToken;
	}

	/**
	 * The OAuth refresh token, or <code>null</code>.
	 */
	String refreshToken() {
		return _refreshToken;
	}

	/**
	 * When the {@link #accessToken()} is due for renewal, or <code>null</code> if it is used until
	 * the service rejects it.
	 */
	Instant renewAt() {
		return _renewAt;
	}

	/**
	 * The plain text to encrypt.
	 */
	byte[] encode() {
		ByteArrayOutputStream buffer = new ByteArrayOutputStream();
		try (DataOutputStream out = new DataOutputStream(buffer)) {
			out.writeByte(FORMAT);
			writeString(out, _accessToken);
			out.writeBoolean(_refreshToken != null);
			if (_refreshToken != null) {
				writeString(out, _refreshToken);
			}
			out.writeBoolean(_renewAt != null);
			if (_renewAt != null) {
				out.writeLong(_renewAt.getEpochSecond());
				out.writeInt(_renewAt.getNano());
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
	static McpSignInTokens decode(byte[] plainText) throws IOException {
		try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(plainText))) {
			int format = in.readUnsignedByte();
			if (format != FORMAT) {
				throw new IOException("Unknown format " + format + ".");
			}
			String accessToken = readString(in);
			String refreshToken = in.readBoolean() ? readString(in) : null;
			Instant renewAt = in.readBoolean() ? Instant.ofEpochSecond(in.readLong(), in.readInt()) : null;
			if (in.available() > 0) {
				throw new IOException("Unexpected data after the tokens.");
			}
			return new McpSignInTokens(accessToken, refreshToken, renewAt);
		} catch (IllegalArgumentException | DateTimeException | ArithmeticException ex) {
			throw new IOException("Invalid encoding of the tokens.");
		}
	}

	private static void writeString(DataOutputStream out, String value) throws IOException {
		byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
		out.writeInt(bytes.length);
		out.write(bytes);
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
		return obj instanceof McpSignInTokens other
			&& _accessToken.equals(other._accessToken)
			&& Objects.equals(_refreshToken, other._refreshToken)
			&& Objects.equals(_renewAt, other._renewAt);
	}

	@Override
	public int hashCode() {
		return Objects.hash(_accessToken, _refreshToken, _renewAt);
	}

	@Override
	public String toString() {
		// Keeps the tokens out of anything that prints this object.
		return "McpSignInTokens[refreshToken=" + (_refreshToken != null) + ", renewAt=" + _renewAt + "]";
	}

}
