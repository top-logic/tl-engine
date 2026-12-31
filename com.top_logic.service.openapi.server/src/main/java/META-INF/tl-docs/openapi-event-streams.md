---
description: Read before letting other systems or a browser receive changes of application data or reached dates as they happen, through an operation of the OpenAPI server that delivers server-sent events (text/event-stream) - the implementation event-stream (EventStreamMethodBuilder) with its sources changes and due-dates, the scripts for the content and the filter, replay-duration, Last-Event-ID and the event reset, the access rights of the account and events of deleted objects, the limits max-streams and max-streams-per-account (tl_openapi_max_streams, tl_openapi_max_streams_per_account, status 503 and 429), a reverse proxy in front of the stream, and clients with curl, fetch and EventSource.
---

# Event streams of the OpenAPI server

An operation of the `OpenApiServer` normally answers once. With the implementation `event-stream`, it keeps the
connection open and sends an event, whenever an object is changed or a date in the data is reached. The client
need not ask again and again.

The format is *server-sent events* (`text/event-stream`): each event has a name, an identifier and one line of JSON.

```
event: ticket
id: 1.1798702783004.23...
data: {"change":"created","number":17}
```

## Configuring the operation

```xml
<operation method="GET" authentication="access-token"
	summary="Reports changes of tickets and due milestones."
>
	<parameters>
		<query-parameter name="status" format="STRING"/>
	</parameters>
	<implementation class="com.top_logic.service.openapi.server.stream.EventStreamMethodBuilder">
		<sources>
			<changes name="ticket"
				description="A ticket was created, changed or deleted."
				types="demo.tickets:Ticket"
			>
				<content><![CDATA[ticket -> change ->
					$status != null && $status != $ticket.get(`demo.tickets:Ticket#status`).get(`tl.model:TLNamedPart#name`) ? null : {
						"number": $ticket.get(`demo.tickets:Ticket#number`)
					}]]></content>
				<schema>{"type": "object", "properties": {"number": {"type": "integer"}}}</schema>
				<example>{"number": 17}</example>
			</changes>
			<due-dates name="milestone-due"
				description="The due date of a milestone is reached."
			>
				<objects>all(`tl.demo.projectManagement:Milestone`)</objects>
				<date>milestone -> $milestone.get(`tl.demo.projectManagement:Milestone#dueDate`)</date>
				<content>milestone -> $milestone.get(`tl.demo.projectManagement:Milestone#name`)</content>
			</due-dates>
		</sources>
	</implementation>
</operation>
```

The demo application `tl-demo-react` contains the complete operation as `GET /api/events`.

The names of the events must be unique in the operation. The name `reset` is reserved. All scripts have the
[parameters of the operation](#parameters-and-filters) as variables.

### Changes of objects

The source `<changes>` observes the objects of the given `types` and of their specializations. The property `kinds`
selects what is an event: `created`, `changed`, `deleted`, by default all of them.

The function `content` has two arguments:

1. the object in its version **after this change**; for a deletion, its last version. If an object is changed twice in
   a short time, there are two events with different versions of the object.
2. the change, an object of the type `tl.changelog:Change`: a `Creation`, an `Update` with its `modifications`, or a
   `Deletion`. Test the kind with ``$change.instanceOf(`tl.changelog:Creation`)``.

The changes are read from the history. A type whose table keeps no history is an error of the configuration, which is
reported at the start of the service. This also applies to the objects of `<due-dates>`.

### Reached dates

The source `<due-dates>` reports the objects whose date is reached. `objects` and `date` work as in a
[due date task](doc:due-date-tasks): `objects` delivers all candidates, and `date` the date of a candidate, or `null`
for none. A changed date is taken into account at once. If the date depends on objects of other types, a change of these
objects is noticed after ten minutes at the latest.

Dates that were reached before the client has connected for the first time are not reported.

### Parameters and filters

There is no separate condition. If `content` delivers `null`, there is no event. Since the parameters of the operation
are variables of the script, each client can select what it receives. The functions that access the current request
(e.g. `requestUrl()`) are not available, since the script runs long after the request has arrived.

An error in a script is logged with the operation and the object. The stream goes on with the next object.

## Access rights

The scripts are executed with the rights of the account of the request, like those of other operations. The rights are
checked for each event at the time it is sent:

- There is no event about an object the account may not read.
- The change contains only the attributes the account may read. If only other attributes were changed, there is no event.
- If the rights to an object change, this is no event, since the object itself has not changed.

A **deleted object** is checked in its last version with the roles the account has now. A role that results from a
[role rule](doc:access-configuration#historic-versions-of-objects) with a path starting at the object holds for a
deleted object only with `history="historic"`, since the current data does not contain the object any more. If clients
with such a role should receive deletions, add this attribute to the rule. A role assigned by other means, or by
a rule with a fixed group, needs nothing.

With `without-security="true"`, the scripts are executed without checks, and are responsible for them. A request without
account is always executed in the system context: such an operation reports everything to everybody, if the scripts do
not prevent this.

The login is checked again every minute with the original request. If the account has been locked, or its token has been
revoked or has expired, the stream ends. For a token of an external OAuth server, this can take up to an hour,
because valid tokens are cached for this time, as for all other requests.

Opening a stream counts as use of a token (*Last used* in the list of tokens), the repeated checks do not. An
`Authenticator` of an application that records something for each request asks `RepeatedCheck.isRepeated(request)`.

## Interruptions

The client sends the last identifier it has received in the header `Last-Event-ID`, when it connects again. The
server then sends everything the client has missed, without gap and without repetition. This also works after
a restart of the application and with another node of a cluster. The identifier is opaque for the client.

Directly after connecting and every 15 seconds, the server sends an identifier without event. A client should
remember this one, too. The class `EventSource` of a browser does this on its own.

The identifier is not encrypted. It tells nothing about objects without event: it names an object only if the client
has received an event about it. As long as there are only changes the account may not see, or without content, the identifier
continues to state the former position, and moves on at fixed times independently of the data. After connecting
again, the server examines these changes once more, with the rights the account has now.

If the client was disconnected longer than `replay-duration` (default `24h`), or if the identifier is invalid, the server
sends the event `reset` with the data `{}`. The client must then load its data again with other operations.
New events follow.

Without `Last-Event-ID`, the stream starts with the present.

## Limits

| Property of `OpenApiServer` | Environment variable | Default | Answer, if exceeded |
|---|---|---|---|
| `max-streams` | `tl_openapi_max_streams` | 200 | 503 with `Retry-After` |
| `max-streams-per-account` | `tl_openapi_max_streams_per_account` | 20 | 429 with `Retry-After` |

The limits apply to each node of a cluster. Requests without account only count for the total number. With the value 0,
no stream can be opened.

An idle stream needs no thread. A client that does not read occupies one thread, until the web server gives up writing.
It holds up neither other clients nor the application. A stream also ends, when the service `OpenApiServer` is restarted,
e.g. after a change of its configuration; the client connects again.

## Reverse proxy and filters

The server sends the headers `Cache-Control: no-cache` and `X-Accel-Buffering: no`, and starts with a long comment, so that
common proxies pass on the events at once. In addition:

- The timeout for reading an answer must be longer than 15 seconds (nginx: `proxy_read_timeout`, default 60 seconds; Apache:
  `ProxyTimeout`).
- The proxy must neither buffer nor compress `text/event-stream` (nginx: `proxy_buffering off`, if `X-Accel-Buffering` is
  ignored; Apache: `flushpackets=on` at `ProxyPass`).
- With HTTP/1.1, a browser opens only six connections to a host. Use HTTP/2 between browser and proxy.

The connection stays open after the servlet has returned. If the application adds a servlet filter of its own for the
path `/api/*`, the filter needs `<async-supported>true</async-supported>` in the `web.xml`.

## Clients

```bash
curl -N -H "Authorization: Bearer $TOKEN" https://host/app/api/events
curl -N -H "Authorization: Bearer $TOKEN" -H "Last-Event-ID: $LAST_ID" https://host/app/api/events
```

The class `EventSource` of a browser cannot send the header `Authorization`. If the operation needs it, use
`fetch` and read the `body` of the response as a stream, or a library based on it. The client is then responsible
for connecting again with `Last-Event-ID`.

The import of an API description into the OpenAPI client of an application skips event streams with a warning: a
TL-Script function waits for the end of the answer.

## API description

The description of the API contains an event stream with the media type `text/event-stream`, its `itemSchema` and an
example. For this reason, it has the version 3.2.0 of the OpenAPI specification, as soon as there is an event stream, otherwise 3.0.3.
The names and descriptions of the events are added to the description of the operation, since common viewers do not
display `itemSchema`. State `description`, `schema` and `example` for each source. The text for `reset` is
`reset-description`; change it, if the description of your API is not in English.

The page of the API description cannot display a stream: its button *Execute* waits for the end of the answer. Give an
example with `curl` in the description of the operation.

## Building blocks

`EventStreamWriter` (package `com.top_logic.layout.servlet` in `tl-core`) writes server-sent events from any servlet, and
`AsyncRequestListener` observes the end of its request. An operation that needs the request itself, e.g. to keep
it open, overrides `ServiceMethod.handle(ServiceRequest, ...)`; `ServiceRequest.isStillAuthenticated()` repeats the check
of the login.
