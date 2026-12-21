---
description: Read before writing a data transfer object, a class for a JSON request or response, or any other JSON serialization - defining msgbuf messages in a .proto file instead of writing POJOs and using Jackson's ObjectMapper, the option lines (NoBinary, NoInterfaces, ...), the msgbuf-generator-maven-plugin in the POM, the TestComment exception for generated packages, create() / writeTo / readXxx with JsonWriter and JsonReader - and when generating message classes or hitting the JsonWriter / de.haumacher.msgbuf.io.Writer compile error.
order: 60
---

# msgbuf Library

The project uses the [msgbuf](https://github.com/msgbuf/msgbuf) library for type-safe protocol message generation from `.proto` files.

## Defining messages

A data transfer object - the payload of a request, a response, an event or a stored JSON document - is a msgbuf message: its fields are declared in a `.proto` file, and the Java class with its accessors and its JSON reader and writer is generated. Do not write such a class by hand, and read and write its JSON with msgbuf's `JsonReader` and `JsonWriter` instead of Jackson's `ObjectMapper`.

### The `.proto` file

The file lies in the source folder `src/main/java`, in the package it declares; the classes are generated next to it. Give the messages a package of their own, e.g. `messages`, so that generated and hand-written classes do not mix:

```proto
package com.example.app.orders.messages;

option NoBinary;
option NoVisit;
option NoListener;
option NoInterfaces;
option NoXml;

/**
 * The orders found by a search.
 */
message OrderList {
	/**
	 * Whether there are more orders than the ones listed.
	 */
	bool truncated;

	/**
	 * The orders, newest first.
	 */
	repeated OrderInfo orders;
}

/**
 * A single order.
 */
message OrderInfo {
	/**
	 * The order number.
	 */
	string number;

	/**
	 * The number of items ordered.
	 */
	int itemCount;
}
```

The comments become the JavaDoc of the generated classes and accessors. The options leave out what a plain JSON object does not need:

| Option | Leaves out |
|---|---|
| `NoBinary` | reading and writing the binary format |
| `NoXml` | reading and writing XML |
| `NoVisit` | the visitor interfaces of a message hierarchy |
| `NoListener` | the support for observing changes of a message |
| `NoInterfaces` | the separation into an interface and an implementation class: each message is a single class |

The values of a `map<string, T>` have one declared type `T`; there is no `map<string, Object>`. A value of arbitrary structure is a field of type `json`: its accessor takes and returns an `Object` consisting of `Map`, `List`, `String`, `Number`, `Boolean` and `null`, and it is embedded in the JSON of the message as it is. Where the value is to be passed on as text without looking into it, a `string` field holding the serialized JSON does as well (`string argsJson`).

### The generator in the POM

The module needs the dependency `de.haumacher.msgbuf:msgbuf-api` (its version is managed by `tl-bom`) and the generator plugin:

```xml
<plugin>
	<groupId>de.haumacher.msgbuf</groupId>
	<artifactId>msgbuf-generator-maven-plugin</artifactId>
	<version>${msgbuf.version}</version>
	<executions>
		<execution>
			<id>generate-protocols</id>
			<goals>
				<goal>generate</goal>
			</goals>
		</execution>
	</executions>
</plugin>
```

Every build of the module then generates the classes of all its `.proto` files. The generated classes are checked in together with the `.proto` file.

### Excluding the generated classes from `TestComment`

Generated classes carry no copyright header, which `TestComment` would report. Exclude their package in the test configuration of the module (`src/test/webapp/WEB-INF/conf/<module>.test.config.xml`):

```xml
<config config:interface="test.com.top_logic.basic.TestComment$Config">
	<ignore>
		<entry value="com.example.app.orders.messages"/>
	</ignore>
</config>
```

An entry names a package, without its sub-packages, or a single class.

### Using a message

The constructor of a generated class is `protected`; an instance is created with the static method `create()`. The setters return the message, so calls can be chained:

```java
OrderList orders = OrderList.create()
	.setTruncated(false)
	.addOrder(OrderInfo.create().setNumber("2026-17").setItemCount(3));

// Write to JSON.
StringW buffer = new StringW();
try (JsonWriter json = new JsonWriter(buffer)) {
	orders.writeTo(json);
}
String text = buffer.toString();

// Read from JSON.
OrderList copy = OrderList.readOrderList(new JsonReader(new StringR(text)));
```

`StringW` and `StringR` are in `de.haumacher.msgbuf.io`, `JsonWriter` and `JsonReader` in `de.haumacher.msgbuf.json`.

A tool of the AI modules answers with `DataClassSerializer.toJson(message, MyTool.class, "myOperation()")` (`tl-ai-core`), which does the writing and logs a failure and answers it as an error message.

### Examples

- `tl-ai-core/src/main/java/com/top_logic/ai/core/tools/integration/messages/messages.proto` - a single message, the smallest example
- `tl-ai-core/src/main/java/com/top_logic/ai/core/tools/model/messages/messages.proto` - the answers of a set of tools, with nested and repeated messages
- `tl-chat/src/main/java/com/top_logic/ai/chat/api/messages/messages.proto` - the messages between the chat client and the server

## Key pitfall: writer types

`de.haumacher.msgbuf.json.JsonWriter` takes `de.haumacher.msgbuf.io.Writer` — **not** `java.io.Writer`. The compiler error "StringWriter cannot be converted to Writer" is misleading because `StringWriter` IS a `java.io.Writer`, but the constructor expects the msgbuf `Writer` interface. The error omits the package, making it look like a standard Java type.

**Correct usage:**

```java
// For in-memory string serialization:
import de.haumacher.msgbuf.io.StringW;
import de.haumacher.msgbuf.json.JsonWriter;

StringW out = new StringW();
try (JsonWriter writer = new JsonWriter(out)) {
    myMessage.writeTo(writer);
}
String json = out.toString();

// To wrap a java.io.Writer (server-side only):
import de.haumacher.msgbuf.server.io.WriterAdapter;

try (JsonWriter writer = new JsonWriter(new WriterAdapter(javaIoWriter))) {
    myMessage.writeTo(writer);
}
```

## Generator plugin

The msgbuf Maven plugin generates Java classes from `.proto` files. Its `generate` goal runs in the phase `generate-sources`, so every `mvn compile` or `mvn install` of the module includes it. To run the generator alone, invoke the goal by plugin prefix, targeting a module that declares the plugin:

```bash
mvn msgbuf-generator:generate -pl com.top_logic.basic
```

The prefix is `msgbuf-generator` (not `msgbuf`); no version is needed — Maven resolves it from the target module's POM (`${msgbuf.version}`).
