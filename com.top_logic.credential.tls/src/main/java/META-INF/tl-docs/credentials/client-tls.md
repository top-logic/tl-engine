---
description: Read before connecting an application to an external HTTP service with mutual TLS (a client certificate), or before building an own HTTP consumer that must support it - the consumer property tls next to credentials, ClientTLS and ClientTLSConfig of tl-basic, SecretClientTLS of tl-credential-tls with the secrets ca, cert and key in PEM format (PKCS#8, PKCS#1, SEC1 keys, certificate chain), what is optional, renewed certificates without restart and TLS session resumption, error messages naming the secrets, the consumers offering tls, the agent card of a remote A2A agent, the consumer pattern with HttpClients.newBuilder (java.net.http) and with an SSLContext for Apache HttpClient.
order: 25
---

# Client TLS (mutual TLS)

A service with mutual TLS accepts a connection only if the client presents a certificate the service trusts, and the client checks the certificate of the service against the CA it was issued by. Client TLS secures the transport: it is set once on the client, independently of the headers each request carries. An HTTP consumer therefore configures it in a property `<tls>` of its own, next to its `<credentials>`, which keep authenticating each request (see [credential providers](doc:credentials/credential-providers)).

The material - the CA certificate, the client certificate and its private key - is kept as [secrets](doc:credentials/secret-sources), each in PEM format, and read by `SecretClientTLS` of the module `tl-credential-tls` (`com.top-logic:tl-credential-tls`, package `com.top_logic.credential.tls`), which an application adds as dependency.

## Configuration

```xml
<tls class="com.top_logic.credential.tls.SecretClientTLS">
	<ca name="my_service_ca"/>
	<cert name="my_service_cert"/>
	<key name="my_service_key"/>
</tls>
<credentials class="com.top_logic.basic.credential.HeaderCredentials" scheme="Bearer">
	<secret name="my_service_api_key"/>
</credentials>
```

- `<tls>` names its implementation with `class`; `SecretClientTLS` takes the material from three secrets:
  - `ca`: the certificate of the CA that signed the certificate of the service. It may hold several certificates, all of them are trusted. Without `ca`, the service is checked against the default trust store of the JVM.
  - `cert`: the client certificate, followed by the certificates of its chain if there are any.
  - `key`: the private key of the client certificate, unencrypted, as PKCS#8 (`-----BEGIN PRIVATE KEY-----`), PKCS#1 (`-----BEGIN RSA PRIVATE KEY-----`) or SEC1 (`-----BEGIN EC PRIVATE KEY-----`).
  - `cert` and `key` are given together. Without both, the client presents no certificate and only checks the service against `ca`. Only one of them, or none of `ca`, `cert` and `key`, is a configuration error.
- `<credentials>` authenticate each request as without client TLS, e.g. with an API key in a header. A service that authenticates the client by its certificate alone needs no `<credentials>`.

A consumer that takes its authentication as one list (see [the authentication list](doc:credentials/credential-providers#the-authentication-list)) gets `SecretClientTLS` as entry `<client-tls>` with the same secrets, next to the entries authenticating each request:

```xml
<authentication>
	<client-tls>
		<ca name="my_service_ca"/>
		<cert name="my_service_cert"/>
		<key name="my_service_key"/>
	</client-tls>
	<api-key>
		<secret name="my_service_api_key"/>
	</api-key>
</authentication>
```

Each of `ca`, `cert` and `key` is a secret source: an element without `class` names a secret of the [secret store](doc:credentials/secret-stores) of the installation, another source is selected by its `class`, e.g. a mounted file:

```xml
<cert class="com.top_logic.basic.credential.FileSecretSource" path="/run/secrets/my-service/tls.crt"/>
```

The secrets appear in the secret overview of the installation like all other secrets, so an administrator sees which of them are missing.

## Renewed certificates

The application starts while the secrets are not provided yet: the TLS context is created without reading a secret, and the secrets are read whenever a connection is opened:

- The first connection after the secrets are provided uses them.
- A replaced secret, e.g. a renewed client certificate, is used for the next connection without a restart. Unchanged secrets are recognized by their SHA-256 fingerprint and not parsed again.
- TLS lets a client resume a session it has established before, without presenting its certificate again. When the secrets have changed since the previous connection, the sessions established with the previous material are dropped, so the next connection performs a full handshake with the renewed material, also to a service the client has talked to before.
- A connection that is already open, e.g. one the HTTP client keeps for later requests, keeps the identity it was established with until it is closed.

## Errors

A problem with the material fails the TLS handshake of the connection, and the consumer reports the failure of its request:

- Secrets their source does not hold are reported together: `The TLS material is incomplete, missing: CA certificate (my_service_ca), Client certificate (my_service_cert), Private key (my_service_key).`
- A secret that cannot be read, or holds nothing of its kind in PEM format, is reported with its name, e.g. `The secret "Client certificate (my_service_cert)" holds no certificate in PEM format.`
- A service whose certificate is not signed by `ca` fails the handshake with the standard certificate path error of the JVM.

No message contains the content of a secret.

## Consumers

The LLM providers take the client certificate as `<client-tls>` entry of their `<authentication>`, also for their model discovery; a provider whose TLS material is not available is inactive like one without its credentials.

These HTTP consumers of the engine offer `<tls>` next to their `<credentials>`:

- the web search engines (Brave, Tavily),
- the connections to issue trackers (`tl-tracker`), and with them the `FeedbackService` of `tl-ai-feedback`,
- the MCP client (HTTP transport),
- the A2A client (each remote agent),
- the embedder of `tl-search`,
- the OpenAPI client: `<tls>` of the service for TL-Script functions of external APIs (`ServiceMethodRegistry`), used for all its APIs, independently of the security scheme an API declares.

The A2A client reads the agent card of a remote agent with the `<tls>` of the agent, so a server that already demands a client certificate for the card is reachable, but without the headers of its `<credentials>`. Redirects are not followed, so the certificate presented for the card goes only to the host of the configured card URL; the calls, which carry both, go only to the origin of the card URL and the configured `endpoint-origins` of the agent, never to another address the card names.

## An own consumer

The configuration of a consumer inherits the mixin `ClientTLSConfig` of `tl-basic`, which declares the property `tls` (a `PolymorphicConfiguration<? extends ClientTLS>`). The consumer instantiates it with its other properties; without `<tls>` the instance is `null`:

```java
public interface Config<I extends MyConsumer> extends PolymorphicConfiguration<I>, ClientTLSConfig {
	...
}

ClientTLS tls = context.getInstance(config.getTls());
```

`ClientTLS` hands over the TLS settings as an `SSLContext` (`getSSLContext()`), which every HTTP library accepts, and answers `isAvailable()` without contacting a server, so a consumer can stop offering its service while the material is missing. The consumer creates the context once, with its client, and keeps it, so that the client can resume TLS sessions.

A client of `java.net.http` is created with `HttpClients.newBuilder(ClientTLS)`, which sets the context if there is one:

```java
_client = HttpClients.newBuilder(tls).connectTimeout(Duration.ofSeconds(30)).build();
```

A client of Apache HttpClient 5 gets the context through its connection manager:

```java
HttpClientBuilder builder = org.apache.hc.client5.http.impl.classic.HttpClients.custom();
if (sslContext != null) {
	builder.setConnectionManager(PoolingHttpClientConnectionManagerBuilder.create()
		.setTlsSocketStrategy(new DefaultClientTlsStrategy(sslContext))
		.build());
}
```

Each request is then authenticated by the `<credentials>` as described in [a consumer of an HTTP service](doc:credentials/credential-providers#a-consumer-of-an-http-service).
