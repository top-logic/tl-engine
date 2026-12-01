---
description: Read before connecting an application to an external HTTP service with mutual TLS (a client certificate), or before building an own HTTP consumer that must support it - ClientTLSCredentials and SecretClientTLS of tl-credential-tls, the secrets ca, cert and key in PEM format (PKCS#8, PKCS#1, SEC1 keys, certificate chain), what is optional, renewed certificates without restart and TLS session resumption, error messages naming the secrets, CredentialProvider.configure(HttpClient.Builder).
order: 25
---

# Client TLS (mutual TLS)

A service with mutual TLS accepts a connection only if the client presents a certificate the service trusts, and the client checks the certificate of the service against the CA it was issued by. The CA certificate, the client certificate and its private key are kept as [secrets](doc:credentials/secret-sources), each in PEM format. A client certificate is a credential like an API key, so client TLS is configured in the `<credentials>` of an HTTP consumer, with `ClientTLSCredentials` of the module `tl-credential-tls` (`com.top-logic:tl-credential-tls`, package `com.top_logic.credential.tls`), which an application adds as dependency.

## Configuration

```xml
<credentials class="com.top_logic.credential.tls.ClientTLSCredentials">
	<tls>
		<ca name="my_service_ca"/>
		<cert name="my_service_cert"/>
		<key name="my_service_key"/>
	</tls>
	<credentials class="com.top_logic.basic.credential.HeaderCredentials" scheme="Bearer">
		<secret name="my_service_api_key"/>
	</credentials>
</credentials>
```

- `<tls>` (a `SecretClientTLS`) holds the TLS material:
  - `ca`: the certificate of the CA that signed the certificate of the service. It may hold several certificates, all of them are trusted. Without `ca`, the service is checked against the default trust store of the JVM.
  - `cert`: the client certificate, followed by the certificates of its chain if there are any.
  - `key`: the private key of the client certificate, unencrypted, as PKCS#8 (`-----BEGIN PRIVATE KEY-----`), PKCS#1 (`-----BEGIN RSA PRIVATE KEY-----`) or SEC1 (`-----BEGIN EC PRIVATE KEY-----`).
  - `cert` and `key` are given together. Without both, the client presents no certificate and only checks the service against `ca`. Only one of them, or none of `ca`, `cert` and `key`, is a configuration error.
- The nested `<credentials>` authenticate each request in addition, e.g. with an API key in a header (see [credential providers](doc:credentials/credential-providers)). Without them, the requests carry no credentials of their own.

Each of `ca`, `cert` and `key` is a secret source: an element without `class` names a secret of the [secret store](doc:credentials/secret-stores) of the installation, another source is selected by its `class`, e.g. a mounted file:

```xml
<cert class="com.top_logic.basic.credential.FileSecretSource" path="/run/secrets/my-service/tls.crt"/>
```

The secrets appear in the secret overview of the installation like all other secrets, so an administrator sees which of them are missing.

## Renewed certificates

The application starts while the secrets are not provided yet. The secrets are read whenever a connection is opened:

- The first connection after the secrets are provided uses them.
- A replaced secret, e.g. a renewed client certificate, is used for the next connection without a restart. Unchanged secrets are recognized by their SHA-256 fingerprint and not parsed again.
- TLS lets a client resume a session it has established before, without presenting its certificate again. When the secrets have changed since the previous connection, the sessions established with the previous material are dropped, so the next connection performs a full handshake with the renewed material.
- A connection that is already open, e.g. one the HTTP client keeps for later requests, keeps the identity it was established with until it is closed.

## Errors

A problem with the material fails the TLS handshake of the connection, and the consumer reports the failure of its request:

- Secrets their source does not hold are reported together: `The TLS material is incomplete, missing: CA certificate (my_service_ca), Client certificate (my_service_cert), Private key (my_service_key).`
- A secret that cannot be read, or holds nothing of its kind in PEM format, is reported with its name, e.g. `The secret "Client certificate (my_service_cert)" holds no certificate in PEM format.`
- A service whose certificate is not signed by `ca` fails the handshake with the standard certificate path error of the JVM.

No message contains the content of a secret.

## Consumers

Every HTTP consumer of the engine that builds a client of the JDK (`java.net.http.HttpClient`) supports client TLS through its `<credentials>`: the LLM providers (including their model discovery), the web search engines, the MCP client, the A2A client, the embedder of `tl-ai-index` and the Gitea tool. The A2A client reads the card of a remote agent without credentials, also without the client certificate; the calls to the agent use them.

An own consumer lets its credentials set up the client it builds, once, and authenticates each request as usual (see [a consumer of an HTTP service](doc:credentials/credential-providers#a-consumer-of-an-http-service)):

```java
HttpClient.Builder clientBuilder = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30));
_credentials.configure(clientBuilder);
_client = clientBuilder.build();
```

`CredentialProvider.configure(HttpClient.Builder)` leaves the client unchanged for providers that authenticate each request only; `ClientTLSCredentials` sets the TLS context of its secrets and lets its nested credentials configure the client as well.
