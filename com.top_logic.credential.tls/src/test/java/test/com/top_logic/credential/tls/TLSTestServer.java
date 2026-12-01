/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.credential.tls;

import java.io.IOException;
import java.net.InetAddress;
import java.security.cert.X509Certificate;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;

import test.com.top_logic.credential.tls.TLSTestMaterial.Identity;

/**
 * TLS server on an ephemeral port of the loopback interface that requires a client certificate,
 * answers each completed handshake with one byte, and keeps its sessions, so that a client may
 * resume them.
 *
 * <p>
 * The connections are served one after the other.
 * </p>
 */
public final class TLSTestServer implements AutoCloseable {

	/**
	 * The byte the server sends after a completed handshake.
	 */
	public static final int ANSWER = 42;

	/**
	 * Timeout of each blocking step in seconds, a bound for a broken test only.
	 */
	public static final int TIMEOUT_SECONDS = 30;

	private final SSLServerSocket _socket;

	private final AtomicInteger _fullHandshakes = new AtomicInteger();

	/**
	 * Per served connection, the subject of the client certificate or the failure.
	 */
	private final BlockingQueue<Object> _results = new LinkedBlockingQueue<>();

	/**
	 * Starts a {@link TLSTestServer}.
	 *
	 * @param authority
	 *        The CA of the clients.
	 * @param server
	 *        The certificate the server presents.
	 */
	public TLSTestServer(TLSTestMaterial authority, Identity server) throws IOException {
		SSLContext context = authority.serverContext(server, _fullHandshakes);
		_socket = (SSLServerSocket) context.getServerSocketFactory().createServerSocket(0, 1,
			InetAddress.getLoopbackAddress());
		_socket.setNeedClientAuth(true);
		Thread thread = new Thread(this::serve, "TLSTestServer-" + getPort());
		thread.setDaemon(true);
		thread.start();
	}

	/**
	 * The port the server listens on.
	 */
	public int getPort() {
		return _socket.getLocalPort();
	}

	/**
	 * The number of handshakes in which the server checked a client certificate, i.e. that did
	 * not resume a session.
	 */
	public int getFullHandshakes() {
		return _fullHandshakes.get();
	}

	private void serve() {
		while (!_socket.isClosed()) {
			SSLSocket connection;
			try {
				connection = (SSLSocket) _socket.accept();
			} catch (IOException ex) {
				// Closed.
				return;
			}
			try (SSLSocket served = connection) {
				served.setSoTimeout(TIMEOUT_SECONDS * 1000);
				served.startHandshake();
				X509Certificate client = (X509Certificate) served.getSession().getPeerCertificates()[0];
				served.getOutputStream().write(ANSWER);
				served.getOutputStream().flush();
				_results.add(client.getSubjectX500Principal().getName());
			} catch (Throwable ex) {
				_results.add(ex);
			}
		}
	}

	/**
	 * Connects to this server with the given client context and reads the answer.
	 *
	 * <p>
	 * A failure to verify the client certificate is reported to the client when it reads the
	 * answer, not by the handshake (TLS 1.3).
	 * </p>
	 *
	 * @return The subject of the certificate the client presented, as the server sees it.
	 * @throws IOException
	 *         If the connection fails on the side of the client.
	 * @throws ExecutionException
	 *         If the connection fails on the side of the server only.
	 */
	public String connect(SSLContext client) throws IOException, ExecutionException, InterruptedException,
			TimeoutException {
		try (SSLSocket socket =
			(SSLSocket) client.getSocketFactory().createSocket(TLSTestMaterial.LOOPBACK, getPort())) {
			socket.setSoTimeout(TIMEOUT_SECONDS * 1000);
			socket.startHandshake();
			int answer = socket.getInputStream().read();
			if (answer != ANSWER) {
				throw new IOException("Unexpected answer: " + answer);
			}
		}
		Object result = _results.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
		if (result == null) {
			throw new TimeoutException("No result of the server.");
		}
		if (result instanceof Throwable failure) {
			throw new ExecutionException(failure);
		}
		return (String) result;
	}

	@Override
	public void close() throws IOException {
		_socket.close();
	}

}
