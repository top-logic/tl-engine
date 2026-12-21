/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.credential.tls;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.Principal;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;

import javax.net.ssl.KeyManager;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLContextSpi;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLServerSocketFactory;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSessionContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509ExtendedKeyManager;
import javax.net.ssl.X509ExtendedTrustManager;

import org.bouncycastle.asn1.pkcs.PrivateKeyInfo;
import org.bouncycastle.asn1.x9.X9ObjectIdentifiers;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.openssl.PEMKeyPair;
import org.bouncycastle.openssl.PEMParser;
import org.bouncycastle.openssl.jcajce.JcaPEMKeyConverter;

import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.credential.ClientTLS;
import com.top_logic.basic.credential.SecretSource;
import com.top_logic.basic.credential.SecretSourceFormat;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ComputationEx2;
import com.top_logic.basic.util.ResKey;

/**
 * {@link ClientTLS} whose material - the CA certificate, the client certificate and its private
 * key, each in PEM format - is kept in {@link SecretSource secrets}.
 *
 * <pre>
 * &lt;tls class="com.top_logic.credential.tls.SecretClientTLS"&gt;
 *   &lt;ca name="my_service_ca"/&gt;
 *   &lt;cert name="my_service_cert"/&gt;
 *   &lt;key name="my_service_key"/&gt;
 * &lt;/tls&gt;
 * </pre>
 *
 * <p>
 * The {@link Config#getCa() CA certificate} is optional: without it, the server is checked against
 * the default trust store of the JVM. The {@link Config#getCert() client certificate} and its
 * {@link Config#getKey() private key} are optional together: without them, the client does not
 * authenticate itself, and the server is only checked against the configured CA.
 * </p>
 *
 * <p>
 * The {@link #getSSLContext() SSL context} is created without reading a secret: its key and trust
 * managers read the secrets whenever a connection is opened, and build the managers anew once a
 * secret has changed (by its SHA-256 fingerprint). An application therefore starts while the
 * secrets are not provided yet, the first connection after they are provided uses them, and a
 * renewed secret is used without a restart.
 * </p>
 *
 * <p>
 * Whenever the context creates a connection, it checks whether the secrets have changed since the
 * previous connection. If so, it invalidates the TLS sessions the context has kept, so that the
 * next handshake is a full one with the renewed material instead of resuming a session established
 * with the previous material. A connection that is already open keeps the identity it was
 * established with until it is closed.
 * </p>
 *
 * <p>
 * Secrets their source does not hold fail the TLS handshake
 * with a {@link MissingMaterialException} naming all of them. A secret that cannot be read or
 * holds nothing of its kind in PEM format fails it with a {@link ClientTLSException} naming the
 * secret. The certificate of the server is checked before the client certificate is asked for, so
 * both are raised by the trust manager. No message contains a secret, and no exception of the PEM
 * parser, which might quote its input, is passed on.
 * </p>
 *
 * <p>
 * The private key is accepted in the formats PKCS#8 (<code>PRIVATE KEY</code>), PKCS#1
 * (<code>RSA PRIVATE KEY</code>) and SEC1 (<code>EC PRIVATE KEY</code>), unencrypted. The secret
 * of the client certificate may hold the certificates of its chain after the client certificate,
 * the secret of the CA certificate several trusted certificates.
 * </p>
 *
 * @see SecretSource#lookup()
 *
 * @implNote The PEM format is read with the {@link PEMParser} of Bouncy Castle.
 */
public class SecretClientTLS extends AbstractConfiguredInstance<SecretClientTLS.Config> implements ClientTLS {

	/**
	 * Configuration options for {@link SecretClientTLS}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config extends PolymorphicConfiguration<SecretClientTLS> {

		/**
		 * Tag name of this configuration in a list of
		 * {@link com.top_logic.basic.credential.Authentication}s.
		 */
		String TAG_NAME = "client-tls";

		/**
		 * @see #getCa()
		 */
		String CA = "ca";

		/**
		 * @see #getCert()
		 */
		String CERT = "cert";

		/**
		 * @see #getKey()
		 */
		String KEY = "key";

		/**
		 * The certificate of the CA the certificate of the server is signed by, in PEM format.
		 *
		 * <p>
		 * The secret may hold several certificates, all of them are trusted. If not given, the
		 * server is checked against the default trust store of the JVM.
		 * </p>
		 */
		@Name(CA)
		@Label("CA certificate")
		@Format(SecretSourceFormat.class)
		PolymorphicConfiguration<? extends SecretSource> getCa();

		/**
		 * @see #getCa()
		 */
		void setCa(PolymorphicConfiguration<? extends SecretSource> value);

		/**
		 * The client certificate in PEM format, followed by the certificates of its chain if there
		 * are any.
		 *
		 * <p>
		 * Given together with the {@link #getKey() private key}. If both are missing, the client
		 * does not authenticate itself with a certificate.
		 * </p>
		 */
		@Name(CERT)
		@Label("Client certificate")
		@Format(SecretSourceFormat.class)
		PolymorphicConfiguration<? extends SecretSource> getCert();

		/**
		 * @see #getCert()
		 */
		void setCert(PolymorphicConfiguration<? extends SecretSource> value);

		/**
		 * The private key of the {@link #getCert() client certificate}, unencrypted in PEM format.
		 */
		@Name(KEY)
		@Label("Private key")
		@Format(SecretSourceFormat.class)
		PolymorphicConfiguration<? extends SecretSource> getKey();

		/**
		 * @see #getKey()
		 */
		void setKey(PolymorphicConfiguration<? extends SecretSource> value);

	}

	/**
	 * Protocol of the {@link SSLContext}: the newest TLS version both sides speak.
	 */
	private static final String PROTOCOL = "TLS";

	/**
	 * Alias of the client key in the in-memory key store.
	 */
	private static final String KEY_ALIAS = "client";

	/**
	 * Password of the client key in the in-memory key store, which never leaves this object.
	 */
	private static final char[] KEY_PASSWORD = KEY_ALIAS.toCharArray();

	private static final String CA_ALIAS_PREFIX = "ca-";

	private static final String FINGERPRINT_ALGORITHM = "SHA-256";

	private static final String EC_ALGORITHM = "EC";

	/**
	 * The CA certificate, <code>null</code> if the server is checked against the default trust
	 * store.
	 */
	private final Secret _ca;

	/**
	 * The client certificate, <code>null</code> if the client presents no certificate.
	 */
	private final Secret _cert;

	/**
	 * The private key, <code>null</code> if and only if {@link #_cert} is <code>null</code>.
	 */
	private final Secret _key;

	private volatile Material _material;

	/**
	 * Creates a {@link SecretClientTLS} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public SecretClientTLS(InstantiationContext context, Config config) {
		super(context, config);
		_ca = secret(context, I18NConstants.CA_CERTIFICATE, config.getCa());
		Secret cert = secret(context, I18NConstants.CLIENT_CERTIFICATE, config.getCert());
		Secret key = secret(context, I18NConstants.PRIVATE_KEY, config.getKey());
		if (_ca == null && cert == null && key == null) {
			error(context, I18NConstants.ERROR_NO_TLS_MATERIAL);
		}
		if ((cert == null) != (key == null)) {
			error(context, I18NConstants.ERROR_CLIENT_CERTIFICATE_INCOMPLETE);
			cert = null;
			key = null;
		}
		_cert = cert;
		_key = key;
	}

	private static Secret secret(InstantiationContext context, ResKey part,
			PolymorphicConfiguration<? extends SecretSource> config) {
		if (config == null) {
			return null;
		}
		return new Secret(part, context.getInstance(config));
	}

	private static void error(InstantiationContext context, ResKey message) {
		I18NRuntimeException error = new I18NRuntimeException(message);
		context.error(error.getMessage(), error);
	}

	/**
	 * Creates an {@link SSLContext} presenting the client certificate of the secrets and trusting
	 * servers signed by the CA of the secrets.
	 *
	 * <p>
	 * No secret is read here; the secrets are read whenever a connection is opened.
	 * </p>
	 */
	@Override
	public SSLContext getSSLContext() {
		try {
			SSLContext secretContext = SSLContext.getInstance(PROTOCOL);
			KeyManager[] keyManagers = _cert == null ? null : new KeyManager[] { new SecretKeyManager() };
			secretContext.init(keyManagers, new TrustManager[] { new SecretTrustManager() }, null);
			return new SSLContext(new RenewingContextSpi(secretContext), secretContext.getProvider(),
				secretContext.getProtocol()) {
				// Instantiation of the protected constructor.
			};
		} catch (GeneralSecurityException ex) {
			throw new IllegalStateException("No " + PROTOCOL + " context: " + ex.getMessage(), ex);
		}
	}

	/**
	 * Whether the sources hold all configured secrets now.
	 *
	 * <p>
	 * Whether the secrets hold valid material is not checked, a failure is reported by the TLS
	 * handshake.
	 * </p>
	 *
	 * @see SecretSource#isAvailable()
	 */
	@Override
	public boolean isAvailable() {
		return available(_ca) && available(_cert) && available(_key);
	}

	private static boolean available(Secret secret) {
		return secret == null || secret.source().isAvailable();
	}

	/**
	 * The key and trust managers built from the current secrets.
	 *
	 * @throws MissingMaterialException
	 *         If the sources do not hold some of the secrets.
	 * @throws ClientTLSException
	 *         If a secret cannot be read or holds nothing of its kind; the message names the
	 *         secret.
	 */
	private Material material() throws ClientTLSException {
		String ca = read(_ca);
		String cert = read(_cert);
		String key = read(_key);
		ResKey missing = null;
		missing = addMissing(missing, _ca, ca);
		missing = addMissing(missing, _cert, cert);
		missing = addMissing(missing, _key, key);
		if (missing != null) {
			throw new MissingMaterialException(I18NConstants.ERROR_TLS_MATERIAL_MISSING__SECRETS.fill(missing));
		}
		byte[] fingerprint = fingerprint(ca, cert, key);
		Material current = _material;
		if (current != null && MessageDigest.isEqual(current.fingerprint(), fingerprint)) {
			return current;
		}
		Material result = build(ca, cert, key, fingerprint);
		_material = result;
		return result;
	}

	/**
	 * The fingerprint of the current values of the secrets, an absent secret included.
	 *
	 * @return The fingerprint, <code>null</code> if a secret cannot be read.
	 */
	private byte[] currentFingerprint() {
		try {
			return fingerprint(read(_ca), read(_cert), read(_key));
		} catch (ClientTLSException ex) {
			// Reported by the handshake.
			return null;
		}
	}

	private static String read(Secret secret) throws ClientTLSException {
		return secret == null ? null : secret.read();
	}

	private static ResKey addMissing(ResKey missing, Secret secret, String value) {
		if (secret == null || value != null) {
			return missing;
		}
		ResKey label = secret.label();
		return missing == null ? label : I18NConstants.TLS_SECRET_LIST__FIRST_REST.fill(missing, label);
	}

	/**
	 * The {@link #material()}, <code>null</code> if it cannot be read.
	 *
	 * <p>
	 * For the key manager, whose methods cannot report a failure: the trust manager has failed the
	 * handshake with the reason before.
	 * </p>
	 */
	private Material materialOrNull() {
		try {
			return material();
		} catch (ClientTLSException ex) {
			return null;
		}
	}

	private Material build(String caPem, String certPem, String keyPem, byte[] fingerprint)
			throws ClientTLSException {
		X509ExtendedKeyManager keys = _cert == null ? null : keyManager(certPem, keyPem);
		X509ExtendedTrustManager trust = trustManager(caPem);
		return new Material(fingerprint, keys, trust);
	}

	private X509ExtendedKeyManager keyManager(String certPem, String keyPem) throws ClientTLSException {
		List<X509Certificate> chain = certificates(_cert, certPem);
		PrivateKey key = privateKey(_key, keyPem);
		try {
			KeyStore keys = KeyStore.getInstance(KeyStore.getDefaultType());
			keys.load(null, null);
			keys.setKeyEntry(KEY_ALIAS, key, KEY_PASSWORD, chain.toArray(new Certificate[0]));
			KeyManagerFactory factory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
			factory.init(keys, KEY_PASSWORD);
			return first(factory.getKeyManagers(), X509ExtendedKeyManager.class);
		} catch (GeneralSecurityException | IOException ex) {
			// The message names the secrets only; the exception may describe the key.
			throw new ClientTLSException(I18NConstants.ERROR_NO_KEY_STORE__CERT_KEY_PROBLEM.fill(_cert.label(),
				_key.label(), ex.getClass().getName()));
		}
	}

	private X509ExtendedTrustManager trustManager(String caPem) throws ClientTLSException {
		try {
			TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
			if (_ca == null) {
				factory.init((KeyStore) null);
			} else {
				List<X509Certificate> authorities = certificates(_ca, caPem);
				KeyStore trusted = KeyStore.getInstance(KeyStore.getDefaultType());
				trusted.load(null, null);
				for (int n = 0; n < authorities.size(); n++) {
					trusted.setCertificateEntry(CA_ALIAS_PREFIX + (n + 1), authorities.get(n));
				}
				factory.init(trusted);
			}
			return first(factory.getTrustManagers(), X509ExtendedTrustManager.class);
		} catch (GeneralSecurityException | IOException ex) {
			throw new IllegalStateException("No trust manager: " + ex.getMessage(), ex);
		}
	}

	private static List<X509Certificate> certificates(Secret secret, String pem) throws ClientTLSException {
		List<X509Certificate> result = new ArrayList<>();
		JcaX509CertificateConverter converter = new JcaX509CertificateConverter();
		try (PEMParser parser = new PEMParser(new StringReader(pem))) {
			for (Object entry = parser.readObject(); entry != null; entry = parser.readObject()) {
				if (entry instanceof X509CertificateHolder holder) {
					result.add(converter.getCertificate(holder));
				}
			}
		} catch (IOException | CertificateException | RuntimeException ex) {
			// The exception of the parser is dropped: it may quote its input.
			throw new ClientTLSException(
				I18NConstants.ERROR_INVALID_CERTIFICATE__SECRET_PROBLEM.fill(secret.label(), ex.getClass().getName()));
		}
		if (result.isEmpty()) {
			throw new ClientTLSException(I18NConstants.ERROR_NO_CERTIFICATE__SECRET.fill(secret.label()));
		}
		return result;
	}

	private static PrivateKey privateKey(Secret secret, String pem) throws ClientTLSException {
		// The default name of EC keys is known to the Bouncy Castle provider only, the keys are
		// created by the providers of the JVM.
		JcaPEMKeyConverter converter =
			new JcaPEMKeyConverter().setAlgorithmMapping(X9ObjectIdentifiers.id_ecPublicKey, EC_ALGORITHM);
		try (PEMParser parser = new PEMParser(new StringReader(pem))) {
			for (Object entry = parser.readObject(); entry != null; entry = parser.readObject()) {
				if (entry instanceof PrivateKeyInfo info) {
					// PKCS#8
					return converter.getPrivateKey(info);
				}
				if (entry instanceof PEMKeyPair pair) {
					// PKCS#1 or SEC1, the public key of SEC1 is optional.
					return converter.getPrivateKey(pair.getPrivateKeyInfo());
				}
			}
		} catch (IOException | RuntimeException ex) {
			// The exception of the parser is dropped: it may quote the key.
			throw new ClientTLSException(
				I18NConstants.ERROR_INVALID_PRIVATE_KEY__SECRET_PROBLEM.fill(secret.label(), ex.getClass().getName()));
		}
		throw new ClientTLSException(I18NConstants.ERROR_NO_PRIVATE_KEY__SECRET.fill(secret.label()));
	}

	private static <T> T first(Object[] managers, Class<T> type) throws NoSuchAlgorithmException {
		for (Object manager : managers) {
			if (type.isInstance(manager)) {
				return type.cast(manager);
			}
		}
		throw new NoSuchAlgorithmException("No " + type.getSimpleName() + ".");
	}

	private static byte[] fingerprint(String... values) {
		MessageDigest digest;
		try {
			digest = MessageDigest.getInstance(FINGERPRINT_ALGORITHM);
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
		for (String value : values) {
			if (value == null) {
				// Not configured or absent.
				digest.update((byte) 1);
				continue;
			}
			byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
			digest.update((byte) 0);
			digest.update(Integer.toString(bytes.length).getBytes(StandardCharsets.US_ASCII));
			digest.update((byte) 0);
			digest.update(bytes);
		}
		return digest.digest();
	}

	/**
	 * A secret of the TLS material.
	 */
	private static final class Secret {

		private final ResKey _part;

		private final SecretSource _source;

		/**
		 * Creates a {@link Secret}.
		 *
		 * @param part
		 *        The part of the material the secret holds, e.g. the CA certificate.
		 * @param source
		 *        Where the secret is read from.
		 */
		Secret(ResKey part, SecretSource source) {
			_part = part;
			_source = source;
		}

		/**
		 * Where the secret is read from.
		 */
		SecretSource source() {
			return _source;
		}

		/**
		 * How a message names this secret: the part of the material and the
		 * {@link SecretSource#reference() reference} of its source.
		 */
		ResKey label() {
			ResKey reference = _source.reference();
			return reference == null ? _part : I18NConstants.TLS_SECRET__PART_REFERENCE.fill(_part, reference);
		}

		/**
		 * The current value of the secret, <code>null</code> if its source does not hold it.
		 *
		 * <p>
		 * Read in a system context of its own on a thread without thread context: a secret store
		 * in the database needs one, and connections are opened on the threads of the HTTP
		 * client as well.
		 * </p>
		 *
		 * @throws ClientTLSException
		 *         If the secret is present but cannot be read.
		 */
		String read() throws ClientTLSException {
			try {
				ComputationEx2<String, RuntimeException, RuntimeException> lookup = _source::lookup;
				if (!ThreadContextManager.Module.INSTANCE.isActive()) {
					return lookup.run();
				}
				return ThreadContext.inContextOrSystem(SecretClientTLS.class, lookup);
			} catch (I18NRuntimeException ex) {
				throw new ClientTLSException(
					I18NConstants.ERROR_TLS_SECRET_UNREADABLE__SECRET_PROBLEM.fill(label(), ex.getErrorKey()));
			}
		}
	}

	/**
	 * {@link SSLContextSpi} of the {@link #getSSLContext() SSL context}, delegating to a context
	 * with the key and trust managers of the secrets.
	 *
	 * <p>
	 * Before a connection is created, the secrets are compared with those of the previous
	 * connection. If they have changed, the sessions of the client are invalidated, so that the
	 * handshake of the connection is not a resumption of a session established with other
	 * material.
	 * </p>
	 */
	private final class RenewingContextSpi extends SSLContextSpi {

		private final SSLContext _delegate;

		/**
		 * The fingerprint of the secrets at the previous connection, <code>null</code> before the
		 * first connection or if a secret could not be read.
		 */
		private byte[] _checked;

		RenewingContextSpi(SSLContext delegate) {
			_delegate = delegate;
		}

		/**
		 * Invalidates the sessions of the client, if the secrets have changed since the previous
		 * connection.
		 */
		synchronized void checkMaterial() {
			byte[] current = currentFingerprint();
			byte[] previous = _checked;
			_checked = current;
			if (previous != null && (current == null || !MessageDigest.isEqual(previous, current))) {
				SSLSessionContext sessions = _delegate.getClientSessionContext();
				for (Enumeration<byte[]> ids = sessions.getIds(); ids.hasMoreElements();) {
					SSLSession session = sessions.getSession(ids.nextElement());
					if (session != null) {
						session.invalidate();
					}
				}
			}
		}

		@Override
		protected void engineInit(KeyManager[] km, TrustManager[] tm, SecureRandom sr) {
			throw new UnsupportedOperationException("The context is initialized with the secrets.");
		}

		@Override
		protected SSLSocketFactory engineGetSocketFactory() {
			return new RenewingSocketFactory(this, _delegate.getSocketFactory());
		}

		@Override
		protected SSLServerSocketFactory engineGetServerSocketFactory() {
			return _delegate.getServerSocketFactory();
		}

		@Override
		protected SSLEngine engineCreateSSLEngine() {
			checkMaterial();
			return _delegate.createSSLEngine();
		}

		@Override
		protected SSLEngine engineCreateSSLEngine(String host, int port) {
			checkMaterial();
			return _delegate.createSSLEngine(host, port);
		}

		@Override
		protected SSLSessionContext engineGetServerSessionContext() {
			return _delegate.getServerSessionContext();
		}

		@Override
		protected SSLSessionContext engineGetClientSessionContext() {
			return _delegate.getClientSessionContext();
		}

		@Override
		protected SSLParameters engineGetDefaultSSLParameters() {
			return _delegate.getDefaultSSLParameters();
		}

		@Override
		protected SSLParameters engineGetSupportedSSLParameters() {
			return _delegate.getSupportedSSLParameters();
		}
	}

	/**
	 * {@link SSLSocketFactory} checking the secrets before each socket it creates.
	 *
	 * @see RenewingContextSpi#checkMaterial()
	 */
	private static final class RenewingSocketFactory extends SSLSocketFactory {

		private final RenewingContextSpi _context;

		private final SSLSocketFactory _delegate;

		RenewingSocketFactory(RenewingContextSpi context, SSLSocketFactory delegate) {
			_context = context;
			_delegate = delegate;
		}

		@Override
		public String[] getDefaultCipherSuites() {
			return _delegate.getDefaultCipherSuites();
		}

		@Override
		public String[] getSupportedCipherSuites() {
			return _delegate.getSupportedCipherSuites();
		}

		@Override
		public Socket createSocket() throws IOException {
			_context.checkMaterial();
			return _delegate.createSocket();
		}

		@Override
		public Socket createSocket(Socket socket, String host, int port, boolean autoClose) throws IOException {
			_context.checkMaterial();
			return _delegate.createSocket(socket, host, port, autoClose);
		}

		@Override
		public Socket createSocket(Socket socket, InputStream consumed, boolean autoClose) throws IOException {
			_context.checkMaterial();
			return _delegate.createSocket(socket, consumed, autoClose);
		}

		@Override
		public Socket createSocket(String host, int port) throws IOException {
			_context.checkMaterial();
			return _delegate.createSocket(host, port);
		}

		@Override
		public Socket createSocket(String host, int port, InetAddress localHost, int localPort)
				throws IOException {
			_context.checkMaterial();
			return _delegate.createSocket(host, port, localHost, localPort);
		}

		@Override
		public Socket createSocket(InetAddress host, int port) throws IOException {
			_context.checkMaterial();
			return _delegate.createSocket(host, port);
		}

		@Override
		public Socket createSocket(InetAddress address, int port, InetAddress localAddress, int localPort)
				throws IOException {
			_context.checkMaterial();
			return _delegate.createSocket(address, port, localAddress, localPort);
		}
	}

	/**
	 * The managers built from one version of the secrets.
	 *
	 * @param fingerprint
	 *        The fingerprint of the secrets the managers are built from.
	 * @param keys
	 *        The key manager presenting the client certificate, <code>null</code> without client
	 *        certificate.
	 * @param trust
	 *        The trust manager checking the server.
	 */
	private record Material(byte[] fingerprint, X509ExtendedKeyManager keys, X509ExtendedTrustManager trust) {
		// Data only.
	}

	/**
	 * Key manager presenting the client certificate of the current secrets.
	 */
	private final class SecretKeyManager extends X509ExtendedKeyManager {

		private X509ExtendedKeyManager keys() {
			Material material = materialOrNull();
			return material == null ? null : material.keys();
		}

		@Override
		public String[] getClientAliases(String keyType, Principal[] issuers) {
			X509ExtendedKeyManager keys = keys();
			return keys == null ? null : keys.getClientAliases(keyType, issuers);
		}

		@Override
		public String chooseClientAlias(String[] keyType, Principal[] issuers, Socket socket) {
			X509ExtendedKeyManager keys = keys();
			return keys == null ? null : keys.chooseClientAlias(keyType, issuers, socket);
		}

		@Override
		public String chooseEngineClientAlias(String[] keyType, Principal[] issuers, SSLEngine engine) {
			X509ExtendedKeyManager keys = keys();
			return keys == null ? null : keys.chooseEngineClientAlias(keyType, issuers, engine);
		}

		@Override
		public String[] getServerAliases(String keyType, Principal[] issuers) {
			// A client only.
			return null;
		}

		@Override
		public String chooseServerAlias(String keyType, Principal[] issuers, Socket socket) {
			// A client only.
			return null;
		}

		@Override
		public X509Certificate[] getCertificateChain(String alias) {
			X509ExtendedKeyManager keys = keys();
			return keys == null ? null : keys.getCertificateChain(alias);
		}

		@Override
		public PrivateKey getPrivateKey(String alias) {
			X509ExtendedKeyManager keys = keys();
			return keys == null ? null : keys.getPrivateKey(alias);
		}
	}

	/**
	 * Trust manager accepting a server whose certificate the CA of the current secrets signed.
	 */
	private final class SecretTrustManager extends X509ExtendedTrustManager {

		@Override
		public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
			material().trust().checkServerTrusted(chain, authType);
		}

		@Override
		public void checkServerTrusted(X509Certificate[] chain, String authType, Socket socket)
				throws CertificateException {
			material().trust().checkServerTrusted(chain, authType, socket);
		}

		@Override
		public void checkServerTrusted(X509Certificate[] chain, String authType, SSLEngine engine)
				throws CertificateException {
			material().trust().checkServerTrusted(chain, authType, engine);
		}

		@Override
		public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
			material().trust().checkClientTrusted(chain, authType);
		}

		@Override
		public void checkClientTrusted(X509Certificate[] chain, String authType, Socket socket)
				throws CertificateException {
			material().trust().checkClientTrusted(chain, authType, socket);
		}

		@Override
		public void checkClientTrusted(X509Certificate[] chain, String authType, SSLEngine engine)
				throws CertificateException {
			material().trust().checkClientTrusted(chain, authType, engine);
		}

		@Override
		public X509Certificate[] getAcceptedIssuers() {
			Material material = materialOrNull();
			return material == null ? new X509Certificate[0] : material.trust().getAcceptedIssuers();
		}
	}

}
