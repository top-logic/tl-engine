---
description: Read before letting an application read, search, file, comment on or change issues (tickets) in an external issue tracker or attach files to them, or before connecting a further kind of tracker - the module tl-tracker with TrackerService, createProvider for a configured connection, TrackerConnectionKey and places for connections managed by users, TrackerProviderType and provider-types, TrackerProvider, IssueTracker (search, attach, acceptsAttachments), AttachmentException, TrackerConnectionSettings, the credentials and the client TLS (own CA, client certificate) of a connection, the connectors tl-tracker-trac, tl-tracker-jira, tl-tracker-gitea and tl-tracker-github with the permissions they need, the base classes of a connector (TrackerClient, FileUpload, AbstractTrackerProviderType), updating the clients generated from OpenAPI descriptions (tools/trim-openapi.py), and the in-memory tracker for tests.
order: 75
---

# Issue trackers

The module `tl-tracker` gives an application uniform access to the issues of external issue trackers.
It contains the contract and the service; each kind of tracker is connected by a module of its own,
which registers a `TrackerProviderType`. An application depends on the modules of the trackers it
uses, see [Connectors](#connectors).

| Class | Role |
|---|---|
| `TrackerService` | Holds the registered types and opens connections. |
| `TrackerProviderType` | A kind of tracker. Creates the provider of a connection and says how its credentials are sent. |
| `TrackerProvider` | One connection: a server with credentials. Lists the places of the server and gives access to their issues. |
| `IssueTracker` | The issues of one place, e.g. of a repository, a project or a component. |

## Connectors

| Module | Type | Place | URL | Credentials |
|---|---|---|---|---|
| `tl-tracker-trac` | `trac` | component | the Trac environment; it needs the plugin TracXMLRPC | user name and password |
| `tl-tracker-jira` | `jira-cloud` | key of a project | the site, e.g. `https://example.atlassian.net` | e-mail address of the account as user name, and API token |
| `tl-tracker-jira` | `jira-datacenter` | key of a project | the Jira with its context path | personal access token |
| `tl-tracker-gitea` | `gitea` | `owner/repository` | the server | access token |
| `tl-tracker-github` | `github` | `owner/repository` | empty for github.com, or a GitHub Enterprise Server | personal access token |

The user of the connection needs these permissions:

- **Trac**: `XML_RPC`, `TICKET_VIEW`, `TICKET_CREATE`, `TICKET_APPEND` (comments and attachments),
  `TICKET_MODIFY`, and what the workflow requires for closing a ticket.
- **Jira**: browse the project; create, edit, comment on and transition its issues; create
  attachments.
- **Gitea**: a token with the scopes `write:issue`, `read:repository` and `read:user`; write access to
  the repository for labels and for changing issues of other users.
- **GitHub**: a classic token with the scope `repo`, or a fine-grained one with the repository
  permission *Issues* (read and write).

What differs between them:

| | Labels | Search | Attachments |
|---|---|---|---|
| Trac | the keywords of a ticket, free text | the text as it stands | yes. Trac does not check its size limit here, only a web server in front of it does. |
| Jira | free text without white space | all words in the title, or all in the description | if switched on in Jira |
| Gitea | those of the repository | the index of the server, with comments | if switched on for the server |
| GitHub | those of the repository | the text as it stands, up to 256 characters; only the first 1000 hits | no |

Trac and Jira close an issue through their workflow. If the workflow offers no fitting transition, the
change is refused with the transitions there are.

## Opening a connection

A service with one configured connection opens it with `createProvider` and keeps the provider:

```java
TrackerProvider provider = TrackerService.getInstance()
	.createProvider(config.getTracker(), config.getUrl(), config.getUser(), config.getToken(),
		context.getInstance(config.getTls()));
IssueTracker issues = provider.tracker(config.getPlace());
```

- The token is a [secret property](doc:credentials/secret-sources#a-secret-property-in-an-own-service)
  of the service configuration. It is read for each request.
- The user name is only needed for a tracker that authenticates with user name and password
  (`TrackerProviderType.usesUser()`). If it is empty, the secret holds both in the form
  `<user>:<password>`.
- The last argument is the [client TLS](doc:credentials/client-tls) of the connection, for a server
  whose certificate is issued by an own CA or that requires a client certificate. The service
  configuration gets the property `<tls>` by extending `ClientTLSConfig`. `null`, or leaving out the
  argument, selects the default TLS settings of the JVM.
- An empty URL selects the public service of the type, if there is one.
- Opening a connection fails only for an unknown type or an invalid URL or user name. It does not
  contact the server: a missing secret or an unreachable server is reported by the first operation, or
  by `provider.checkPlace(place)`, which returns the problem as message.
- The service declares a dependency on `TrackerService.Module`.

If the users of an application manage connections, the application describes each one with a
`TrackerConnectionKey`, which names the secret and optionally holds the configuration of the client
TLS. `TrackerService.provider(key)` keeps one provider per
key. `places(key)` keeps the places for 30 seconds, and a failure for 5, so a form can ask for them
in each of its evaluations. Call `forget(connection)` when a connection is deleted.

## Working with issues

All operations report failures as `TopLogicException` with a message for the user. The JavaDoc of
`IssueTracker` lists the message keys.

`search(text, state, page, limit)` finds issues by a text in title or description. The text has no
syntax: characters with a meaning in the query language of the tracker do not change the query. Some
trackers search for the text as it stands, others for issues containing all its words. Search for a few
significant words rather than for a sentence.

## Attachments

Not every tracker takes attachments. Ask `acceptsAttachments()` before offering them to a user.

`attach(number, file)` reports a refusal as `AttachmentException`. Its reason tells what to do next:

| `getReason()` | Meaning |
|---|---|
| `NOT_SUPPORTED` | The tracker takes no attachments; no other file will be accepted. |
| `TOO_LARGE` | A smaller file may be accepted. |
| `PERMISSION_DENIED` | The credentials of the connection may not attach files. |
| `FILE_REFUSED` | The tracker does not accept this file for the reason given in the message, e.g. its type. |
| `NOT_CONFIRMED` | The tracker did not answer, or answered with an internal error. The file may be attached nevertheless: look at the issue before attaching it again. |

With any other reason the file is not attached. A file that is already attached under the same name is
kept. Any other `TopLogicException` is not about the file, e.g. rejected
credentials or a missing issue.

## Connecting a further kind of tracker

Implement `TrackerProviderType`, `TrackerProvider` and `IssueTracker` in a module of its own, and
register the type in the configuration of the module:

```xml
<config service-class="com.top_logic.tracker.TrackerService">
	<instance class="com.top_logic.tracker.TrackerService">
		<provider-types>
			<provider-type class="my.module.MyTrackerType"
				name="my-tracker"
			/>
		</provider-types>
	</instance>
</config>
```

- By default, a type sends the secret as bearer token, or with HTTP basic authentication if
  `usesUser()` is `true`. Override `credentials` for anything else.
- Authenticate each request with `TrackerConnectionSettings.authenticate`, which reports a missing
  secret. The URL in the settings is already checked: it ends with a slash and contains no credentials.
- A tracker that keeps its issues in the application itself, e.g. as objects of its model, overrides
  `IssueTracker.isExternal()` with `false`. A question to the user whether a text may be sent then does
  not say that it leaves the application.
- Open the connections with `TrackerConnectionSettings.tls()`, see
  [an own consumer](doc:credentials/client-tls#an-own-consumer).
- Send requests with the client library of the tracker or a client generated from its OpenAPI
  description, see also
  [an HTTP consumer](doc:credentials/credential-providers#a-consumer-of-an-http-service).

The base classes of the existing connectors make all trackers report the same situation in the same
way:

- `TrackerClient` creates the HTTP client with the client TLS of the connection, adds the credentials
  to the requests of the client library, repeats a request with
  fresh credentials after a 401, and translates a failed request with `refusal` and
  `attachmentRefusal`.
- `FileUpload` writes a file as `multipart/form-data` body. Generated clients damage a file name with
  umlauts.
- `AbstractTrackerProviderType` has the configuration of the timeout.
- `RepositoryPlace` reads a place `owner/repository`.

## Updating the generated clients

The clients of Jira, Gitea and GitHub are generated in the build by the `openapi-generator` from a
description of the API in `src/main/openapi/` of the module. The folder contains:

- `*.trimmed.json`: the description of the vendor, reduced to the operations used.
- `operations*.txt`: these operations. An operation used additionally is added here.
- `corrections*.json`: what is changed in the description, each entry with its reason.

To update a description or the list of operations, download the original and run, in the folder of the
module:

```bash
python3 ../tools/trim-openapi.py <original.json> src/main/openapi/<name>.trimmed.json \
	src/main/openapi/operations.txt src/main/openapi/corrections.json
```

| Module | Original |
|---|---|
| `tl-tracker-gitea` | `<server>/swagger.v1.json` of a Gitea of the new version |
| `tl-tracker-github` | `descriptions/api.github.com/api.github.com.2022-11-28.json` in the repository `github/rest-api-description` |
| `tl-tracker-jira`, Cloud | `https://developer.atlassian.com/cloud/jira/platform/swagger-v3.v3.json` |
| `tl-tracker-jira`, Data Center | `https://developer.atlassian.com/cloud/jira/platform/swagger.v3.json` |

Delete the previous file, set the version in the properties of the `pom.xml` and in
`META-INF/tl-libraries/api-description.cdx.json`, check that the license has not changed, and run the
tests of the module.

The client for Jira Data Center is generated from the description of version 2 of the API of Jira
*Cloud*: it has the same operations, and Atlassian publishes the one of Data Center without a license.
`corrections-datacenter.json` contains the differences. If Atlassian removes one of these operations
from version 2, keep the present description.

## Tests

The test jar of `tl-tracker` contains `TrackerTestCase`, the base class for the tests of a connector,
which fails if a secret appears in the log or in an error, `TrackerTLSTestCase`, the base class for the
test of its client TLS (the module needs `tl-credential-tls` and its test jar in the scope `test`), and
`TrackerContainerSetup`, which runs a tracker in a container and skips the tests on a machine without
Docker.

It also contains the `InMemoryTrackerType`. Its trackers keep issues, comments and
attachments in memory; a test sets their size limit for attachments, missing permissions and failures.
