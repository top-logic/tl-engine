---
description: Read before letting an application read, search, file, comment on or change issues (tickets) in an external issue tracker or attach files to them, or before connecting a further kind of tracker - the module tl-tracker with TrackerService, createProvider for a configured connection, TrackerConnectionKey and places for connections managed by users, TrackerProviderType and provider-types, TrackerProvider, IssueTracker (search, attach, acceptsAttachments), AttachmentException, TrackerConnectionSettings, TrackerFailures, the credentials of a connection and the in-memory tracker for tests.
order: 75
---

# Issue trackers

The module `tl-tracker` gives an application uniform access to the issues of external issue trackers.
It contains the contract and the service; each kind of tracker is connected by a module of its own,
which registers a `TrackerProviderType`.

| Class | Role |
|---|---|
| `TrackerService` | Holds the registered types and opens connections. |
| `TrackerProviderType` | A kind of tracker. Creates the provider of a connection and says how its credentials are sent. |
| `TrackerProvider` | One connection: a server with credentials. Lists the places of the server and gives access to their issues. |
| `IssueTracker` | The issues of one place, e.g. of a repository, a project or a component. |

## Opening a connection

A service with one configured connection opens it with `createProvider` and keeps the provider:

```java
TrackerProvider provider = TrackerService.getInstance()
	.createProvider(config.getTracker(), config.getUrl(), config.getUser(), config.getToken());
IssueTracker issues = provider.tracker(config.getPlace());
```

- The token is a [secret property](doc:credentials/secret-sources#a-secret-property-in-an-own-service)
  of the service configuration. It is read for each request.
- The user name is only needed for a tracker that authenticates with user name and password
  (`TrackerProviderType.usesUser()`). If it is empty, the secret holds both in the form
  `<user>:<password>`.
- An empty URL selects the public service of the type, if there is one.
- Opening a connection fails only for an unknown type or an invalid URL or user name. It does not
  contact the server: a missing secret or an unreachable server is reported by the first operation, or
  by `provider.checkPlace(place)`, which returns the problem as message.
- The service declares a dependency on `TrackerService.Module`.

If the users of an application manage connections, the application describes each one with a
`TrackerConnectionKey`, which names the secret. `TrackerService.provider(key)` keeps one provider per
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

Any other `TopLogicException` is not about the file, e.g. an unreachable server or a missing issue. In
all cases the issue itself is unchanged.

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
- Report a request without answer with `TrackerFailures.unreachable`, and refused attachments with the
  factory methods of `AttachmentException`.
- Send requests with the client library of the tracker or a generated client, see also
  [an HTTP consumer](doc:credentials/credential-providers#a-consumer-of-an-http-service).

## Tests

The test jar of `tl-tracker` contains the `InMemoryTrackerType`. Its trackers keep issues, comments and
attachments in memory; a test sets their size limit for attachments, missing permissions and failures.
