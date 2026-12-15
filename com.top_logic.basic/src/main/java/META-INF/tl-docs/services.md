---
description: Read before writing or changing a service (a class extending ConfiguredManagedClass with its TypedRuntimeModule) - its Config interface and property constants, registering it in ModuleSystem and the services configuration, which exception startUp() throws (RuntimeException or ConfigurationError), declaring used services with @ServiceDependencies, and reading the context path through ServletContextService.
order: 49
---

# Services

A service is an object that exists once in the running application, is configured in the application configuration, and is started and stopped with the application. It consists of three parts: the implementation class extending `ConfiguredManagedClass`, its configuration interface, and a `Module` class that identifies the service and gives access to the running instance.

```java
/**
 * Creates links to pages of this application that can be sent by mail.
 */
@ServiceCategory.Of(InterfacesCategory.class)
@ServiceDependencies({
	ServletContextService.Module.class
})
public class PageLinkService extends ConfiguredManagedClass<PageLinkService.Config> {

	/**
	 * Configuration of the {@link PageLinkService}.
	 */
	public interface Config extends ConfiguredManagedClass.Config<PageLinkService> {

		/**
		 * Configuration name for {@link #getHost()}.
		 *
		 * @see #getHost()
		 */
		String HOST = "host";

		/**
		 * Protocol and host name the application is reached by, e.g.
		 * <code>https://www.example.com</code>.
		 */
		@Name(HOST)
		@Mandatory
		String getHost();

	}

	private String _baseUrl;

	/**
	 * Creates a {@link PageLinkService} from configuration.
	 */
	@CalledByReflection
	public PageLinkService(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	protected void startUp() {
		super.startUp();

		String contextPath = ServletContextService.getInstance().getServletContext().getContextPath();
		_baseUrl = getConfig().getHost() + contextPath;
	}

	/**
	 * The link to the page with the given path.
	 */
	public String link(String path) {
		return _baseUrl + path;
	}

	/**
	 * The running {@link PageLinkService}.
	 */
	public static PageLinkService getInstance() {
		return Module.INSTANCE.getImplementationInstance();
	}

	/**
	 * Singleton holder for the {@link PageLinkService}.
	 */
	public static final class Module extends TypedRuntimeModule<PageLinkService> {

		/**
		 * Singleton {@link PageLinkService.Module} instance.
		 */
		public static final Module INSTANCE = new Module();

		private Module() {
			// Singleton constructor.
		}

		@Override
		public Class<PageLinkService> getImplementation() {
			return PageLinkService.class;
		}

	}

}
```

`@ServiceCategory.Of` sorts the service into the list of the services administration, see [service categories](doc:service-categories).

## The configuration interface

- The interface extends `ConfiguredManagedClass.Config<MyService>`. `getConfig()` returns it typed. A service that other services extend makes the interface generic (`Config<I extends MyService> extends ConfiguredManagedClass.Config<I>`), so that the configuration of a subclass can extend it.
- Each property has a constant with its configuration name, used in `@Name`. Its JavaDoc refers to the getter with `@see`, so that both lead to each other. What the property means is documented at the getter: this text becomes the tooltip in the configuration editors.
- A property without which the service cannot work is `@Mandatory`; every other one has a default.
- A value that differs between installations is an alias with an environment variable in the configuration, see [configuration variables](doc:configuration-variables). Passwords and keys are credentials, see [credentials](doc:credentials).

## Registering the service

Two entries in the application configuration of the module make the service part of the application. `ModuleSystem` lists the services that are started, `service-class` configures the instance:

```xml
<services>
	<config service-class="com.top_logic.basic.module.ModuleSystem">
		<instance class="com.top_logic.basic.module.ModuleSystem">
			<modules>
				<module key="com.example.app.PageLinkService$Module" value="true"/>
			</modules>
		</instance>
	</config>

	<config service-class="com.example.app.PageLinkService">
		<instance class="com.example.app.PageLinkService"
			host="%PAGE_LINK_HOST%"
		/>
	</config>
</services>
```

A service that is only used in some installations is switched by an alias as `value` of its `<module>` entry. Code using such a service asks `PageLinkService.Module.INSTANCE.isActive()` first: `getInstance()` fails for a service that is not started.

## Using another service

A service that uses another one names its module in `@ServiceDependencies`. The used service is then started before, stopped after, and started even when `ModuleSystem` does not list it. Without the declaration the order is a matter of chance, and the start fails as soon as it changes.

- Name each service used directly, in `startUp()` as well as later at runtime. The dependencies of the used service need not be repeated.
- The annotations of the superclasses apply as well; a subclass declares only what it uses in addition.
- A dependency that only exists through the configuration - a configured implementation class using another service - is declared there, in the `<dependencies>` of the `<instance>`:

  ```xml
  <dependencies>
  	<dependency key="com.top_logic.basic.reflect.TypeIndex$Module" value="true"/>
  </dependencies>
  ```

- Two services must not depend on each other; the start reports a cyclic dependency.

`ServletContextService` is the service to depend on for everything the servlet container knows about the application: `ServletContextService.getInstance().getServletContext()` gives the context path (`getContextPath()`) without a request at hand.

## Start, stop and errors

The constructor reads the configuration; opening connections, starting threads and using other services belongs into `startUp()`. What `startUp()` has opened, `shutDown()` closes. Call `super` in both, first in `startUp()` and last in `shutDown()`.

An exception in `startUp()` ends the start of the application: the service counts as not started, and the exception is logged with the name of the service. `startUp()` declares no checked exceptions:

- A **technical failure** is a `RuntimeException`. Wrap a checked exception, with a message saying what failed and the original exception as cause; a `RuntimeException` of the called code passes unchanged.
- A **wrong configuration** that somebody can correct is a `ConfigurationError`, with an internationalized message naming the setting.

```java
@Override
protected void startUp() {
	super.startUp();

	Path file = Path.of(getConfig().getTemplateFile());
	try {
		_template = Files.readString(file);
	} catch (IOException ex) {
		throw new RuntimeException("Cannot read the mail template '" + file + "'.", ex);
	}
}
```
