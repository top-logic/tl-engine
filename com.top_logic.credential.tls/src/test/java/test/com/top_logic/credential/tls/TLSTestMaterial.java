/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.credential.tls;

import java.io.IOException;
import java.io.StringWriter;
import java.math.BigInteger;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.net.Socket;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509ExtendedTrustManager;

import org.bouncycastle.asn1.pkcs.PrivateKeyInfo;
import org.bouncycastle.asn1.sec.ECPrivateKey;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.ExtendedKeyUsage;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.asn1.x509.KeyPurposeId;
import org.bouncycastle.asn1.x509.KeyUsage;
import org.bouncycastle.cert.X509v3CertificateBuilder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.openssl.jcajce.JcaPEMWriter;
import org.bouncycastle.openssl.jcajce.JcaPKCS8Generator;
import org.bouncycastle.operator.OperatorCreationException;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.util.io.pem.PemObject;

/**
 * TLS material for tests: a CA issuing server and client certificates, created with Bouncy Castle
 * and written in PEM format.
 */
public final class TLSTestMaterial {

	/**
	 * Host name in the certificate of a server.
	 */
	public static final String LOCALHOST = "localhost";

	/**
	 * Address in the certificate of a server.
	 */
	public static final String LOOPBACK = "127.0.0.1";

	private static final String EC = "EC";

	private static final String SEC1_TYPE = "EC PRIVATE KEY";

	private static final char[] PASSWORD = "test".toCharArray();

	private static final String ALIAS = "entry";

	private static final AtomicLong SERIAL = new AtomicLong(1);

	private final Identity _ca;

	private TLSTestMaterial(Identity ca) {
		_ca = ca;
	}

	/**
	 * Creates a CA with a self-signed certificate.
	 *
	 * @param name
	 *        The common name of the CA.
	 */
	public static TLSTestMaterial createCA(String name) {
		KeyPair keys = rsaKeys();
		X500Name subject = name(name);
		X509v3CertificateBuilder builder = builder(subject, subject, keys);
		try {
			builder.addExtension(Extension.basicConstraints, true, new BasicConstraints(true));
			builder.addExtension(Extension.keyUsage, true, new KeyUsage(KeyUsage.keyCertSign | KeyUsage.cRLSign));
		} catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
		return new TLSTestMaterial(new Identity(sign(builder, keys.getPrivate()), keys));
	}

	/**
	 * The certificate of this CA in PEM format.
	 */
	public String caPem() {
		return _ca.certPem();
	}

	/**
	 * Issues a server certificate for {@link #LOCALHOST} and {@link #LOOPBACK} with an RSA key.
	 */
	public Identity issueServer(String name) {
		return issue(name, rsaKeys(), KeyPurposeId.id_kp_serverAuth);
	}

	/**
	 * Issues a client certificate with an RSA key.
	 */
	public Identity issueClient(String name) {
		return issue(name, rsaKeys(), KeyPurposeId.id_kp_clientAuth);
	}

	/**
	 * Issues a client certificate with an EC key.
	 */
	public Identity issueECClient(String name) {
		try {
			KeyPairGenerator generator = KeyPairGenerator.getInstance(EC);
			generator.initialize(new ECGenParameterSpec("secp256r1"));
			return issue(name, generator.generateKeyPair(), KeyPurposeId.id_kp_clientAuth);
		} catch (GeneralSecurityException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private Identity issue(String name, KeyPair keys, KeyPurposeId purpose) {
		X509v3CertificateBuilder builder = builder(name(name), X500Name.getInstance(
			_ca.certificate().getSubjectX500Principal().getEncoded()), keys);
		try {
			builder.addExtension(Extension.basicConstraints, true, new BasicConstraints(false));
			builder.addExtension(Extension.keyUsage, true, new KeyUsage(KeyUsage.digitalSignature));
			builder.addExtension(Extension.extendedKeyUsage, false, new ExtendedKeyUsage(purpose));
			if (purpose == KeyPurposeId.id_kp_serverAuth) {
				builder.addExtension(Extension.subjectAlternativeName, false, new GeneralNames(new GeneralName[] {
					new GeneralName(GeneralName.dNSName, LOCALHOST),
					new GeneralName(GeneralName.iPAddress, LOOPBACK) }));
			}
		} catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
		return new Identity(sign(builder, _ca.keys().getPrivate()), keys);
	}

	/**
	 * Creates the {@link SSLContext} of a server presenting the given certificate and accepting
	 * clients whose certificate this CA issued.
	 *
	 * @param fullHandshakes
	 *        Counter incremented whenever the server checks a client certificate, i.e. for each
	 *        handshake that does not resume a session.
	 */
	public SSLContext serverContext(Identity server, AtomicInteger fullHandshakes) {
		try {
			KeyStore keys = KeyStore.getInstance(KeyStore.getDefaultType());
			keys.load(null, null);
			keys.setKeyEntry(ALIAS, server.keys().getPrivate(), PASSWORD,
				new Certificate[] { server.certificate() });
			KeyManagerFactory keyFactory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
			keyFactory.init(keys, PASSWORD);

			KeyStore trusted = KeyStore.getInstance(KeyStore.getDefaultType());
			trusted.load(null, null);
			trusted.setCertificateEntry(ALIAS, _ca.certificate());
			TrustManagerFactory trustFactory =
				TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
			trustFactory.init(trusted);

			X509ExtendedTrustManager trust = null;
			for (TrustManager manager : trustFactory.getTrustManagers()) {
				if (manager instanceof X509ExtendedTrustManager extended) {
					trust = extended;
				}
			}
			SSLContext result = SSLContext.getInstance("TLS");
			result.init(keyFactory.getKeyManagers(),
				new TrustManager[] { new CountingTrustManager(trust, fullHandshakes) }, null);
			return result;
		} catch (GeneralSecurityException | IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

	/**
	 * Trust manager of a server counting the checks of client certificates.
	 */
	private static final class CountingTrustManager extends X509ExtendedTrustManager {

		private final X509ExtendedTrustManager _delegate;

		private final AtomicInteger _clientChecks;

		CountingTrustManager(X509ExtendedTrustManager delegate, AtomicInteger clientChecks) {
			_delegate = delegate;
			_clientChecks = clientChecks;
		}

		@Override
		public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
			_clientChecks.incrementAndGet();
			_delegate.checkClientTrusted(chain, authType);
		}

		@Override
		public void checkClientTrusted(X509Certificate[] chain, String authType, Socket socket)
				throws CertificateException {
			_clientChecks.incrementAndGet();
			_delegate.checkClientTrusted(chain, authType, socket);
		}

		@Override
		public void checkClientTrusted(X509Certificate[] chain, String authType, SSLEngine engine)
				throws CertificateException {
			_clientChecks.incrementAndGet();
			_delegate.checkClientTrusted(chain, authType, engine);
		}

		@Override
		public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
			_delegate.checkServerTrusted(chain, authType);
		}

		@Override
		public void checkServerTrusted(X509Certificate[] chain, String authType, Socket socket)
				throws CertificateException {
			_delegate.checkServerTrusted(chain, authType, socket);
		}

		@Override
		public void checkServerTrusted(X509Certificate[] chain, String authType, SSLEngine engine)
				throws CertificateException {
			_delegate.checkServerTrusted(chain, authType, engine);
		}

		@Override
		public X509Certificate[] getAcceptedIssuers() {
			return _delegate.getAcceptedIssuers();
		}
	}

	private static X500Name name(String commonName) {
		return new X500Name("CN=" + commonName);
	}

	private static X509v3CertificateBuilder builder(X500Name subject, X500Name issuer, KeyPair keys) {
		Instant now = Instant.now();
		return new JcaX509v3CertificateBuilder(issuer, BigInteger.valueOf(SERIAL.getAndIncrement()),
			Date.from(now.minus(Duration.ofHours(1))), Date.from(now.plus(Duration.ofDays(1))), subject,
			keys.getPublic());
	}

	private static X509Certificate sign(X509v3CertificateBuilder builder, PrivateKey issuerKey) {
		String algorithm = EC.equals(issuerKey.getAlgorithm()) ? "SHA256withECDSA" : "SHA256withRSA";
		try {
			return new JcaX509CertificateConverter()
				.getCertificate(builder.build(new JcaContentSignerBuilder(algorithm).build(issuerKey)));
		} catch (GeneralSecurityException | OperatorCreationException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private static KeyPair rsaKeys() {
		try {
			KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
			generator.initialize(2048);
			return generator.generateKeyPair();
		} catch (GeneralSecurityException ex) {
			throw new IllegalStateException(ex);
		}
	}

	static String pem(Object... objects) {
		StringWriter buffer = new StringWriter();
		try (JcaPEMWriter writer = new JcaPEMWriter(buffer)) {
			for (Object object : objects) {
				writer.writeObject(object);
			}
		} catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
		return buffer.toString();
	}

	/**
	 * A certificate with its key pair.
	 *
	 * @param certificate
	 *        The certificate.
	 * @param keys
	 *        The keys of the certificate.
	 */
	public record Identity(X509Certificate certificate, KeyPair keys) {

		/**
		 * The certificate in PEM format.
		 */
		public String certPem() {
			return pem(certificate);
		}

		/**
		 * The private key in the traditional PEM format: PKCS#1 for RSA, SEC1 with the curve and
		 * without the optional public key for EC.
		 */
		public String keyPem() {
			PrivateKey key = keys.getPrivate();
			if (!EC.equals(key.getAlgorithm())) {
				return pem(key);
			}
			// The encoding of the JVM keeps the curve in the algorithm identifier of PKCS#8 only,
			// SEC1 needs it in the key structure.
			PrivateKeyInfo info = PrivateKeyInfo.getInstance(key.getEncoded());
			try {
				ECPrivateKey inner = ECPrivateKey.getInstance(info.parsePrivateKey());
				ECParameterSpec curve = ((java.security.interfaces.ECPrivateKey) key).getParams();
				ECPrivateKey sec1 = new ECPrivateKey(curve.getOrder().bitLength(), inner.getKey(), null,
					info.getPrivateKeyAlgorithm().getParameters());
				return pem(new PemObject(SEC1_TYPE, sec1.getEncoded()));
			} catch (IOException ex) {
				throw new IllegalStateException(ex);
			}
		}

		/**
		 * The private key in PKCS#8 PEM format.
		 */
		public String pkcs8KeyPem() {
			try {
				return pem(new JcaPKCS8Generator(keys.getPrivate(), null));
			} catch (IOException ex) {
				throw new IllegalStateException(ex);
			}
		}

		/**
		 * The subject of the certificate in RFC 2253 format.
		 */
		public String subject() {
			return certificate.getSubjectX500Principal().getName();
		}
	}

}
