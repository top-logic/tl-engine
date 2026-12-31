/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mail;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The servers of a mail provider that only know how to sign in, and record with what: for the ways to sign
 * in that GreenMail does not tell apart.
 */
final class FakeMailServer implements AutoCloseable {

	private static final String AUTHENTICATE = "AUTHENTICATE";

	private final ServerSocket _imap = listen();

	private final ServerSocket _smtp = listen();

	private final List<Socket> _sockets = Collections.synchronizedList(new ArrayList<>());

	/** What clients sent to sign in, decoded, with the protocol and the mechanism in front. */
	final List<String> _signIns = Collections.synchronizedList(new ArrayList<>());

	/** The answers to a sign-in that are accepted, decoded. */
	final Set<String> _accepted = ConcurrentHashMap.newKeySet();

	/** The recipients of the mails the server for sending got. */
	final List<String> _recipients = Collections.synchronizedList(new ArrayList<>());

	/** The mechanisms offered. */
	volatile List<String> _mechanisms = List.of("XOAUTH2", "PLAIN");

	/** What the server for reading answers to a refused sign-in. */
	volatile String _imapRefusal = "NO AUTHENTICATE failed.";

	/** What the server for sending answers to a sign-in, <code>null</code> to check it. */
	volatile String _smtpAnswer;

	/** What the server for sending answers to a mail, <code>null</code> to end the connection. */
	volatile String _mailAnswer = "250 2.0.0 OK";

	/** Whether the inbox can be opened after the sign-in. */
	volatile boolean _hasInbox = true;

	FakeMailServer() {
		serve(_imap, this::imap);
		serve(_smtp, this::smtp);
	}

	/** Ends all connections without a word. */
	void dropConnections() throws IOException {
		synchronized (_sockets) {
			for (Socket socket : _sockets) {
				socket.close();
			}
			_sockets.clear();
		}
	}

	/** What a client sends to sign in with a token. */
	static String token(String user, String token) {
		return "user=" + user + "\1auth=Bearer " + token + "\1\1";
	}

	/** What a client sends to sign in with a password. */
	static String password(String mailbox, String user, String password) {
		return mailbox + "\0" + user + "\0" + password;
	}

	int imapPort() {
		return _imap.getLocalPort();
	}

	int smtpPort() {
		return _smtp.getLocalPort();
	}

	@Override
	public void close() throws IOException {
		_imap.close();
		_smtp.close();
	}

	private static ServerSocket listen() {
		try {
			return new ServerSocket(0, 10, InetAddress.getLoopbackAddress());
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	private interface Dialog {
		void run(BufferedReader in, OutputStream out) throws IOException;
	}

	private void serve(ServerSocket server, Dialog dialog) {
		start(() -> {
			while (!server.isClosed()) {
				try {
					Socket socket = server.accept();
					_sockets.add(socket);
					start(() -> {
						try (socket) {
							dialog.run(new BufferedReader(
								new InputStreamReader(socket.getInputStream(), StandardCharsets.ISO_8859_1)),
								socket.getOutputStream());
						} catch (IOException ex) {
							// The client is gone.
						}
					});
				} catch (IOException ex) {
					return;
				}
			}
		});
	}

	private static void start(Runnable task) {
		Thread thread = new Thread(task, "fake-mail-server");
		thread.setDaemon(true);
		thread.start();
	}

	private static void send(OutputStream out, String line) throws IOException {
		out.write((line + "\r\n").getBytes(StandardCharsets.ISO_8859_1));
		out.flush();
	}

	private boolean accepts(String protocol, String mechanism, String encoded) {
		String answer = new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8);
		_signIns.add(protocol + " " + mechanism + " " + answer);
		return _accepted.contains(answer);
	}

	private String capabilities() {
		StringBuilder result = new StringBuilder("CAPABILITY IMAP4rev1 SASL-IR");
		_mechanisms.forEach(mechanism -> result.append(" AUTH=").append(mechanism));
		return result.toString();
	}

	private void imap(BufferedReader in, OutputStream out) throws IOException {
		send(out, "* OK [" + capabilities() + "] ready");
		for (String line = in.readLine(); line != null; line = in.readLine()) {
			String[] words = line.split(" ");
			String tag = words[0];
			switch (words[1].toUpperCase(Locale.ROOT)) {
				case "CAPABILITY" -> {
					send(out, "* " + capabilities());
					send(out, tag + " OK done");
				}
				case AUTHENTICATE -> {
					String answer = words.length > 3 ? words[3] : null;
					if (answer == null) {
						send(out, "+ ");
						answer = in.readLine();
					}
					boolean accepted = accepts("imap", words[2], answer);
					if (!accepted && words[2].equals("XOAUTH2")) {
						// As the providers do: a description of the error, which the client answers.
						send(out, "+ " + Base64.getEncoder().encodeToString("{\"status\":\"400\"}".getBytes()));
						in.readLine();
					}
					send(out, tag + " " + (accepted ? "OK done" : _imapRefusal));
				}
				case "LOGIN" -> {
					_signIns.add("imap LOGIN " + line);
					send(out, tag + " OK done");
				}
				case "LIST" -> {
					send(out, "* LIST (\\HasNoChildren) \"/\" INBOX");
					send(out, tag + " OK done");
				}
				case "EXAMINE", "SELECT" -> {
					if (_hasInbox) {
						send(out, "* 0 EXISTS");
						send(out, "* OK [UIDVALIDITY 1] valid");
						send(out, tag + " OK [READ-ONLY] done");
					} else {
						send(out, tag + " NO User is authenticated but not connected.");
					}
				}
				case "LOGOUT" -> {
					send(out, "* BYE");
					send(out, tag + " OK done");
					return;
				}
				default -> send(out, tag + " OK done");
			}
		}
	}

	private void smtp(BufferedReader in, OutputStream out) throws IOException {
		send(out, "220 ready");
		for (String line = in.readLine(); line != null; line = in.readLine()) {
			String[] words = line.split(" ");
			switch (words[0].toUpperCase(Locale.ROOT)) {
				case "EHLO" -> {
					send(out, "250-localhost");
					send(out, "250 AUTH " + String.join(" ", _mechanisms));
				}
				case "AUTH" -> {
					boolean accepted = accepts("smtp", words[1], words[2]);
					send(out, _smtpAnswer != null ? _smtpAnswer
						: accepted ? "235 2.7.0 done" : "535 5.7.3 Authentication unsuccessful");
				}
				case "RCPT" -> {
					_recipients.add(line);
					send(out, "250 OK");
				}
				case "DATA" -> {
					send(out, "354 go");
					while (!".".equals(in.readLine())) {
						// Skip the mail.
					}
					if (_mailAnswer == null) {
						return;
					}
					send(out, _mailAnswer);
				}
				case "QUIT" -> {
					send(out, "221 bye");
					return;
				}
				default -> send(out, "250 OK");
			}
		}
	}

}
