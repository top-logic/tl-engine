---
description: Read before measuring something in an application or connecting it to a monitoring tool - the MetricsService with its recordings, binders, own metrics (Micrometer counter, timer and gauge in Java, ScriptMetric in TL-Script), thresholds with actions such as a mail (ScriptMetricAction), the retention of the history, the stable node name in containers, the output for Prometheus at /metrics (module tl-monitoring-prometheus, secret tl_metrics_token) and a Grafana dashboard.
order: 55
---

# Monitoring an application

A running application measures itself with [Micrometer](https://micrometer.io): memory, garbage collection, processor load, threads, database connections, commits, logins, tasks, commands and the messages in the log. The service `MetricsService` stores the history of these metrics in the database of the application, compares the values with limits and passes them on to monitoring tools.

- The React administration displays the history under *Administration > Monitoring > Dashboard* (module `tl-monitoring-view`).
- Limits that have been reached appear in the application monitor and in the page `SystemState.jsp`, which an external monitoring can query.
- [Prometheus](#prometheus) fetches the current values with the module `tl-monitoring-prometheus`.

## Metrics of the engine

The service is configured in `top-logic.config.xml`. A module adds the metrics of its own code, e.g. `tl-layout-view` those of the commands.

| Property | Content |
|---|---|
| `binders` | Groups of metrics that are measured, each a Micrometer `MeterBinder`. |
| `recordings` | Metrics whose history is stored, with their label (`label`), their format (`display`: `number`, `percent`, `bytes`, `seconds`) and the tags they are split by. |
| `metrics` | Metrics of the application, see [below](#a-metric-in-tl-script). |
| `thresholds` | Limits, see [below](#limits). |
| `outputs` | Outputs for monitoring tools. |

An application adds entries in its own configuration. An entry with the `name` or `class` of an existing one changes that entry, and `config:operation="remove"` removes it.

Metrics without an entry in `recordings` are available to the outputs only. A recording is split by the values of the tags in `tags`, and additionally, only in the values of each hour, by those in `detail-tags`. Each combination of values is a history of its own, so a tag must have few different values. Never use a user name or a text entered by a user as tag value.

Example: The messages in the log are counted for Log4j 2. An application with another logging system replaces the group:

```xml
<config service-class="com.top_logic.util.metrics.MetricsService">
	<instance>
		<binders>
			<binder class="io.micrometer.core.instrument.binder.logging.Log4j2Metrics"
				config:operation="remove"
			/>
			<binder class="io.micrometer.core.instrument.binder.logging.LogbackMetrics"/>
		</binders>
	</instance>
</config>
```

## A metric in Java

Code that measures something registers its metric at `Metrics.globalRegistry`. It needs no reference to the service. Without a running service, a measurement has no effect.

```java
private static final Counter IMPORTED = Counter.builder("my.import.rows")
	.description("Number of imported rows.")
	.register(Metrics.globalRegistry);

void importRow(Row row) {
	...
	IMPORTED.increment();
}
```

- Keep the counter or timer in a constant or field. Do not look it up by name and tags for each measurement.
- A `Counter` counts events, a `Timer` durations.
- A value that is read, such as the length of a queue, is a `Gauge`. Create it in a `MeterBinder` and list the class in `binders`; the service then also removes it at its end. A gauge is read by the recording thread, without a user and without a transaction. It must return quickly. A failing gauge has no value and does not affect the others.
- For operations with a duration and a result, e.g. calls of an interface, use `OperationMetrics`. It limits the number of different tag values.

The history is stored after adding a recording:

```xml
<recordings>
	<recording name="my.import.rows"
		label="my.metric.importedRows"
	/>
</recordings>
```

The label is a key in the resource files of the application.

## A metric in TL-Script

A value computed from the objects of the application needs configuration only. The class `ScriptMetric` is part of `tl-model-search`:

```xml
<metrics>
	<metric class="com.top_logic.model.search.providers.ScriptMetric"
		name="my.orders.open"
		interval="5min"
		label="my.metric.openOrders"
	>
		<expr>all(`my.module:Order`).filter(o -> !$o.get(`my.module:Order#done`)).size()</expr>
	</metric>
</metrics>
```

- The metric is recorded without an entry in `recordings`, and the dashboard has a tile for it.
- The expression runs without a user, so it sees all objects. A failing or slow expression is reported in the log and does not delay the other metrics.
- `interval` is the time between two computations. Choose a longer time for an expensive one.
- A value computed from the database is the same on all nodes of a cluster. Set `cluster-wide="false"` for a value that belongs to the single node.

A metric computed in Java extends `CustomMetric` and is listed the same way.

## Limits

```xml
<thresholds>
	<threshold name="my.orders.open"
		error="500"
		min-duration="10min"
		warning="100"
	>
		<actions>
			<action class="com.top_logic.model.search.providers.ScriptMetricAction">
				<expr>sendMail(
					subject: "State of " + $metric + " on " + $node + ": " + $state,
					to: "admin@example.com",
					body: $message.localize()
				)</expr>
			</action>
		</actions>
	</threshold>
</thresholds>
```

- `direction="below"` makes low values a problem.
- The limit must be exceeded for the time `min-duration`, so that a short peak causes no alert.
- If a metric is split by tags, the limits apply to each part. For a duration, the average of a recording interval counts, for a counter the number of events in the interval.
- A warning is displayed in the application monitor. An error additionally makes `SystemState.jsp` report that the application is not OK.
- The actions run once for each change of the state, also when the metric is back to normal. The script of a `ScriptMetricAction` has the variables `$metric`, `$value`, `$state` (`"ok"`, `"warning"`, `"error"`), `$node` and `$message`, a text for users in all languages. It runs in a transaction without a user.
- `sendMail()` requires the module `tl-mail-smtp` with a configured mail server.

The engine defines limits for the memory in use after a garbage collection (`jvm.memory.usage.after.gc`), for threads blocking each other (`jvm.threads.deadlocked`) and for the use of the connection pools (`tl.db.connections.usage`). The use of a pool can exceed 100 %: The size of the pool is no hard limit for the connections it lends.

## Interval and retention

| Variable | Environment variable | Default | Meaning |
|---|---|---|---|
| `%METRICS_INTERVAL%` | `tl_metrics_interval` | `1min` | Time between two recordings, at most one hour. |
| `%METRICS_MINUTE_RETENTION%` | `tl_metrics_minute_retention` | `7d` | How long the values of each recording are kept. Afterwards, only the values of whole hours are left. |
| `%METRICS_HOUR_RETENTION%` | `tl_metrics_hour_retention` | `365d` | How long the values of each hour are kept. |

Own scripts read the history with `monitorMetricHistory()`, e.g. `monitorMetricHistory("jvm.memory.used")`. `monitorMetrics()` lists the recorded metrics. Both belong to `tl-monitoring-view` and require access to the administration.

## Node name in containers

Each node of a cluster has a history of its own. It is stored under the name of the node, by default the host name. A container often gets another host name with each start. The dashboard would then show a new node after each start. Set a name that stays the same and is unique within the cluster:

```
-Dcom.top_logic.util.sched.task.SystemPropertyTaskClusterNodeName=node1
```

or give the container a fixed host name.

## Warning of Micrometer in the log

When the first output is attached, Micrometer warns that values measured before are lost. This is intended and has no consequences: the service starts with the application. The logging configuration of the engine suppresses the message. An application with its own logging configuration sees it once per start, unless it contains the same entry:

```xml
<Logger name="io.micrometer.core.instrument.composite.CompositeMeterRegistry"
	level="error"
/>
```

## Prometheus

The module `tl-monitoring-prometheus` delivers all metrics at the path `/metrics` of the application, in the text format of Prometheus. The path is available as soon as the secret `tl_metrics_token` is set. Without it, the application answers with the status 404.

1. Add the dependency `com.top-logic:tl-monitoring-prometheus` to the application.
2. Set the token in the React administration under *System > Secrets*: Open *Set secret* for `tl_metrics_token`, create a token with *Generate*, copy it with *Copy* and save. It takes effect at once. Any other [secret source](doc:credentials/secret-sources) works as well, e.g. the environment variable `tl_metrics_token`.
3. Add the application to the file `prometheus.yml`. In a cluster, list each node, not the load balancer:

```yaml
scrape_configs:
  - job_name: "my-app"
    scheme: https
    metrics_path: "/my-app/metrics"
    authorization:
      type: Bearer
      credentials_file: "/etc/prometheus/my-app.token"
    static_configs:
      - targets: ["node1.example.com:443", "node2.example.com:443"]
```

The file `/etc/prometheus/my-app.token` contains the token. After a restart of Prometheus, the page *Status > Target health* of its user interface shows whether the values can be read.

- The token belongs to the application and to no user account. It allows reading the metrics only. The personal access token of a user is not accepted.
- Prometheus replaces the dots in the names of the metrics and appends the unit: `tl.db.connections.active` becomes `tl_db_connections_active`, `jvm.memory.used` becomes `jvm_memory_used_bytes`.
- Restrict the path in the reverse proxy to the address of the Prometheus server, if the application is reachable from the internet.

Another monitoring tool is connected with a class implementing `MetricsOutput`, which provides a Micrometer registry and is listed in `outputs`.

## Grafana

[Grafana](https://grafana.com/grafana/download) displays the values stored by Prometheus, e.g. of several applications on one page.

1. Under *Connections > Data sources*, add a source of the type *Prometheus* with the address of the Prometheus server, e.g. `http://localhost:9090`.
2. Create a dashboard under *Dashboards > New* and add a visualization for this source.
3. Enter a query, for example:

| Query | Meaning |
|---|---|
| `sum by (instance) (jvm_memory_used_bytes{area="heap"})` | Used memory of each node |
| `tl_users_active` | Logged-in users |
| `sum by (instance) (rate(tl_commands_seconds_count[5m]))` | Commands per second |
| `sum(rate(tl_commands_seconds_sum[5m])) / sum(rate(tl_commands_seconds_count[5m]))` | Average duration of a command |
| `sum by (level) (increase(log4j2_events_total{level=~"warn\|error"}[1h]))` | Warnings and errors in the log in one hour |

4. Choose the unit of the values and, for a gauge or a single value, the colors of the limits under *Thresholds*.
