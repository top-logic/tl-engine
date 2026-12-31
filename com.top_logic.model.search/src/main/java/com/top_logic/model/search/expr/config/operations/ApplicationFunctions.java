/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import static com.top_logic.model.search.expr.SearchExpression.*;
import static com.top_logic.model.search.expr.WithFlatMapSemantics.*;

import java.text.MessageFormat;
import java.util.Arrays;
import java.util.Collection;
import java.util.Map;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.AliasManager;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.col.TypedAnnotatable;
import com.top_logic.basic.col.TypedAnnotatable.Property;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.exception.ErrorSeverity;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.module.ManagedClass;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.basic.thread.CancelScope;
import com.top_logic.basic.util.ResKey;
import com.top_logic.event.infoservice.InfoServiceItemMessageFragment;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.db2.KBSchemaUtil;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonalConfiguration;
import com.top_logic.layout.basic.DefaultDisplayContext;
import com.top_logic.layout.basic.fragments.Fragments;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.ScriptAbort;
import com.top_logic.model.search.expr.ScriptLog;
import com.top_logic.model.search.expr.SideEffect;
import com.top_logic.model.search.expr.config.operations.app.I18NConstants;
import com.top_logic.util.TLContext;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.error.TopLogicException;

/**
 * TL-Script functions accessing the session, the configuration and the logs of the application.
 */
@ScriptPrefix("")
public class ApplicationFunctions extends TLScriptFunctions {

	private static final Property<Map<String, Object>> SCRIPT_STATE = TypedAnnotatable.propertyMap("scriptState");

	/**
	 * Returns the user currently logged on to the system in whose context the running script is
	 * executed. The result is not a contact (<code>Contacts:PersonContact</code>) but the actual
	 * application access (<code>tl.accounts:Person</code>).
	 *
	 * @return The user currently logged in.
	 */
	@Label("Current user")
	@SideEffectFree
	@Unfiltered
	@ResultType("tl.accounts:Person")
	public static TLObject currentUser() {
		return TLContextManager.getSubSession().getPerson();
	}

	/**
	 * Loads a value that was saved under the specified key in the session or the user's personal
	 * settings and returns it.
	 *
	 * @param key
	 *        Key under which the value is stored in the session or the user's personal settings. Type:
	 *        Character string.
	 * @param persistent
	 *        Whether the value should be read from the user's personal settings (<code>true</code>) or from
	 *        the session state (<code>false</code>).
	 * @return The stored value without the business objects that the current user is not allowed to see
	 *         (any more). Type: Number/string/truth value/subject object/list.
	 */
	@Label("Read session state")
	@SideEffectFree
	@Unfiltered
	public static Object loadFromSession(@Mandatory Object key, boolean persistent,
			@UsesSecurity boolean withSecurity) {
		String name = asString(key);
		Object result;
		if (persistent) {
			PersonalConfiguration configuration = PersonalConfiguration.getPersonalConfiguration();
			result = configuration.getJSONValue(name);
			if (!isValid(result)) {
				configuration.setValue(name, null);
				return null;
			}
		} else {
			Map<String, Object> values = DefaultDisplayContext.getDisplayContext().getSessionContext().get(SCRIPT_STATE);
			result = values.get(name);
			if (!isValid(result)) {
				values.remove(name);
				return null;
			}
		}
		return discoverable(normalizeValue(result), withSecurity);
	}

	/** Whether the value does not contain objects that are deleted in the meantime. */
	private static boolean isValid(Object value) {
		if (value instanceof TLObject object) {
			return object.tValid();
		}
		if (value instanceof Collection<?> collection) {
			return collection.stream().allMatch(ApplicationFunctions::isValid);
		}
		if (value instanceof Map<?, ?> map) {
			return isValid(map.values()) && isValid(map.keySet());
		}
		return true;
	}

	/**
	 * Saves a value in the user session. If <code>persistent</code> is set to <code>false</code>,
	 * the value is lost after the user logs out. With <code>persistent: true</code>, the value is
	 * saved under the specified key in the user's personal settings and is still available after a
	 * new login.
	 *
	 * @param value
	 *        The value to be saved. Type: Number, character string, truth value, specialized object or list
	 *        of these values.
	 * @param key
	 *        Key under which the value is saved in the session or the user's personal settings. Type:
	 *        Character string.
	 * @param persistent
	 *        Whether the value should be retained after a logout/login of the user.
	 * @return The value that was previously saved under the specified key, without the business objects
	 *         that the current user is not allowed to see (any more). Type: Number, character string, truth
	 *         value, specialized object or list of these values.
	 */
	@Label("Set session state")
	@Unfiltered
	public static Object storeInSession(@Mandatory Object value, @Mandatory Object key, boolean persistent,
			@UsesSecurity boolean withSecurity) {
		String name = asString(key);
		Object before;
		if (persistent) {
			PersonalConfiguration configuration = PersonalConfiguration.getPersonalConfiguration();
			before = configuration.getJSONValue(name);
			configuration.setJSONValue(name, value);
		} else {
			before = DefaultDisplayContext.getDisplayContext().getSessionContext().mkMap(SCRIPT_STATE).put(name, value);
		}
		return discoverable(normalizeValue(before), withSecurity);
	}

	/**
	 * Generates an error message on the user interface. The script is aborted.
	 *
	 * <p>
	 * <b>Message with character strings</b>
	 * </p>
	 *
	 * <pre>throw('Error', 'Invalid username');</pre>
	 *
	 * <p>
	 * <b>Output:</b>
	 * </p>
	 *
	 * <p>
	 * <img/>
	 * </p>
	 *
	 * <p>
	 * <b>Message with internationalized texts)</b>
	 * </p>
	 *
	 * <pre>{
	 *    message = #("Fehler"&#64;de, "Error"&#64;en);
	 *    details = #("Ungültiger Username"&#64;de, "Invalid username"&#64;en);
	 *
	 *    throw($message, $details);
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b>
	 * </p>
	 *
	 * <p>
	 * <b>German: </b>
	 * </p>
	 *
	 * <p>
	 * <img/>
	 * </p>
	 *
	 * <p>
	 * <b>English: </b>
	 * </p>
	 *
	 * <p>
	 * <img/>
	 * </p>
	 *
	 * <p>
	 * <b>Script abort by message</b>
	 * </p>
	 *
	 * <pre>{
	 *    userName = "test";
	 *    if($userName.length() &lt; 8, throw("Name to short!", "Choose a longer username"), info("Good Name!"));
	 *    a = new(`my.module:MyClass`);
	 *    $a.set(`my.module:MyClass#userName`, $userName);
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b>
	 * </p>
	 *
	 * <p>
	 * <img/>
	 * </p>
	 *
	 * <p>
	 * The script is canceled and no new object with the user name is created.
	 * </p>
	 *
	 * <p>
	 * <b>Example with value parameter</b>
	 * </p>
	 *
	 * <pre>{
	 *    userId = 1234;
	 *    if($userId &lt; 10000,
	 *       throw("Ungültige Benutzer-ID", "ID muss größer als 10000 sein", $userId),
	 *       info("Gültige Benutzer-ID: " + $userId)
	 *    );
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b>
	 * </p>
	 *
	 * <p>
	 * <img/>
	 * </p>
	 *
	 * <p>
	 * The script is aborted and the user ID is passed as a value with the exception. This value can
	 * be caught by a try()-catch function.
	 * </p>
	 *
	 * @param message
	 *        The main message of the message. Type: Character string/internationalized text.
	 * @param details
	 *        Details about <code>message</code>. Type: Character string/internationalized text. Default: No
	 *        details.
	 * @param value
	 *        An additional value that is passed with the exception. Can be caught by the catch function in
	 *        try(). Default: No value.
	 * @return Nothing, if the message is <code>null</code>. Otherwise, the call does not return.
	 */
	@Label("Script abort")
	@Effect(SideEffect.NONE)
	@Unfiltered
	@Name("throw")
	@ResultType(ofArgument = 0)
	public static Object abort(@Mandatory Object message, Object details, Object value) {
		ResKey messageKey = toMessage(message);
		if (messageKey != null) {
			TopLogicException problem = new ScriptAbort(messageKey, value);
			problem.initSeverity(ErrorSeverity.WARNING);
			ResKey detailsKey = toMessage(details);
			if (detailsKey != null) {
				problem.initDetails(detailsKey);
			}
			throw problem;
		}
		return null;
	}

	private static ResKey toMessage(Object value) {
		return value == null || value instanceof ResKey ? (ResKey) value : ResKey.text(value.toString());
	}

	/**
	 * Creates a message on the user interface without interrupting the script. The
	 * <code>level</code> determines how the message is displayed.
	 *
	 * <p>
	 * <b>Message without details (string)</b>
	 * </p>
	 *
	 * <pre>info('Hello');</pre>
	 *
	 * <p>
	 * <b>Output:</b>
	 * </p>
	 *
	 * <p>
	 * <img/>
	 * </p>
	 *
	 * <p>
	 * <b>Message with details (string)</b>
	 * </p>
	 *
	 * <pre>info('Hello', 'How are you?')</pre>
	 *
	 * <p>
	 * <b>Output:</b>
	 * </p>
	 *
	 * <p>
	 * <img/>
	 * </p>
	 *
	 * <p>
	 * <b>Message with details (internationalized text)</b>
	 * </p>
	 *
	 * <pre>{
	 *    message = #("Hallo"&#64;de, "Hello"&#64;en);
	 *    details = #("Wie geht es dir?"&#64;de, "How are you?"&#64;en);
	 *    info($message, $details);
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b>
	 * </p>
	 *
	 * <p>
	 * <b>German: </b>
	 * </p>
	 *
	 * <p>
	 * <img/>
	 * </p>
	 *
	 * <p>
	 * <b>English: </b>
	 * </p>
	 *
	 * <p>
	 * <img/>
	 * </p>
	 *
	 * <p>
	 * <b>Message with a level</b>
	 * </p>
	 *
	 * <pre>info('Import finished', 'Completed with 3 warnings', 'warn');</pre>
	 *
	 * <p>
	 * Displays the message as a warning. The level may also be passed as a named argument
	 * (<code>level: 'warn'</code>).
	 * </p>
	 *
	 * @param message
	 *        The main message of the message. Type: String/Internationalized text.
	 * @param detail
	 *        Details about <code>message</code>. Type: String/Internationalized text. Default: No details.
	 * @param level
	 *        How the message is displayed, one of <code>info</code>, <code>warn</code> or
	 *        <code>error</code> (case-insensitive). Type: String.
	 * @return Always <code>null</code>.
	 */
	@Label("Message to the user")
	@Unfiltered
	@ResultType(ofArgument = 0)
	public static Object info(@Mandatory Object message, Object detail,
			@StringDefault(ScriptLog.DEFAULT_LEVEL) Object level) {
		HTMLFragment content = toFragment(message);
		if (content != null) {
			Level severity = ScriptLog.parse(level);
			ScriptLog.showInUI(severity,
				detail == null ? content : new InfoServiceItemMessageFragment(content, toFragment(detail)));
		}
		return null;
	}

	private static HTMLFragment toFragment(Object value) {
		return value instanceof HTMLFragment fragment ? fragment : Fragments.message(toMessage(value));
	}

	/**
	 * Writes an entry to the application log. The <code>level</code> determines the severity of the
	 * log entry.
	 *
	 * <p>
	 * <b>Simple log message</b>
	 * </p>
	 *
	 * <pre>log('Hello');</pre>
	 *
	 * <p>
	 * <b>Output </b>(in log)<b>:</b> Hello
	 * </p>
	 *
	 * <p>
	 * <b>Placeholder Log Message</b>
	 * </p>
	 *
	 * <pre>log('Current date: {0}. Current week day: {1}', today(), today().toUserCalendar().dayOfWeek())</pre>
	 *
	 * <p>
	 * <b>Output </b>(in log)<b>: </b>Current date: 14.02.22 16:00. Current week day: 2
	 * </p>
	 *
	 * <p>
	 * <b>Placeholder with too few arguments</b>
	 * </p>
	 *
	 * <pre>log('Current date: {0}. Current week day: {1}')</pre>
	 *
	 * <p>
	 * <b>Output</b> (in log): Current date: {0}. Current week day: {1}.
	 * </p>
	 *
	 * <p>
	 * Since no arguments were specified, the placeholders are not replaced and output like this.
	 * </p>
	 *
	 * <p>
	 * <b>Placeholder with too many arguments</b>
	 * </p>
	 *
	 * <pre>log('Current date: {0}', today(), today().toUserCalendar().dayOfWeek())</pre>
	 *
	 * <p>
	 * <b>Output</b> (in log): Current date: 14.02.22 16:00
	 * </p>
	 *
	 * <p>
	 * There are more arguments than placeholders, so the second argument is ignored.
	 * </p>
	 *
	 * <p>
	 * <b>Log message with a level</b>
	 * </p>
	 *
	 * <pre>log('Disk almost full: {0}%', $percentage, level: 'warn')</pre>
	 *
	 * <p>
	 * <b>Output</b> (in log, as a warning): Disk almost full: 95%
	 * </p>
	 *
	 * @param level
	 *        The severity of the log entry, one of <code>debug</code>, <code>info</code>,
	 *        <code>warn</code>, <code>error</code> or <code>fatal</code> (case-insensitive). As the message
	 *        may be followed by an arbitrary number of <code>arguments</code>, the level can only be passed
	 *        as a named argument. Type: String.
	 * @param message
	 *        The message to be written to the log. If <code>arguments</code> is also specified,
	 *        placeholders in the form of {0}...{n} can be defined in the message. If the message contains a
	 *        placeholder but there is no argument to fill it, {n} is written to the message in plain text.
	 *        Type: String.
	 * @param arguments
	 *        Arguments to be inserted into the placeholders of <code>message</code> in the specified order.
	 *        If no or too few placeholders are specified, then not all arguments will be used. Type: Set.
	 */
	@Label("Log entry")
	public static void log(@StringDefault(ScriptLog.DEFAULT_LEVEL) Object level, @Mandatory Object message,
			Object... arguments) {
		Level severity = ScriptLog.parse(level);
		String text = asString(message);
		if (arguments.length > 0) {
			text = MessageFormat.format(text, Arrays.stream(arguments)
				.map(value -> value instanceof ResKey ? asString(value) : value)
				.toArray());
		}
		Logger.log("Script (" + whoAmI() + ") reported: " + text, ApplicationFunctions.class, severity);
	}

	private static String whoAmI() {
		TLContext context = TLContext.getContext();
		if (context == null) {
			return "no context";
		}
		Person user = context.getCurrentPersonWrapper();
		if (user != null) {
			return user.getName();
		}
		return context.getContextId();
	}

	/**
	 * Stops the script execution for the configured time.
	 *
	 * <p>
	 * <b>Example 1</b>
	 * </p>
	 *
	 * <pre>sleep(5000);</pre>
	 *
	 * <p>
	 * The execution of the script is stopped for 5 seconds.
	 * </p>
	 *
	 * @param timeInMillis
	 *        Time in milliseconds that should be waited for. Type: Number.
	 */
	@Label("Waiting")
	public static void sleep(@Mandatory Object timeInMillis, EvalContext definitions) {
		long sleepTime = asLong(CALL, timeInMillis);
		try {
			CancelScope scope = definitions.getCancelScope();
			if (scope == null) {
				CancelScope.sleep(sleepTime);
			} else {
				scope.interruptibly(() -> {
					Thread.sleep(sleepTime);
					return null;
				});
			}
		} catch (InterruptedException ex) {
			// Stop waiting, but keep the information for the caller.
			Thread.currentThread().interrupt();
		}
	}

	/**
	 * Replaces all configuration variables (aliases) occurring in a text with their values. A
	 * configuration variable (alias) is written as its name enclosed in percent signs, e.g.
	 * <code>%HOST%</code>. Its value is defined in the application configuration and can be
	 * overridden by an environment variable or a value stored in the application.
	 *
	 * <p>
	 * To read the value of a single configuration variable (alias) by its name, use
	 * <code>configVariable(name)</code> instead, e.g.
	 * <code>configVariable('TRANSLATION_ENABLED')</code>.
	 * </p>
	 *
	 * <pre>resolveAlias('%HOST%:%PORT%')</pre>
	 *
	 * <p>
	 * <b>Output:</b> localhost:8090
	 * </p>
	 *
	 * <p>
	 * Provided that <code>localhost</code> was specified for the configuration variable (alias)
	 * <code>%HOST%</code> in the configuration, and <code>8090</code> was specified for
	 * <code>%PORT%</code>.
	 * </p>
	 *
	 * @param text
	 *        The text containing the configuration variables (aliases) to replace. Type: String.
	 * @return The given text in which each configuration variable (alias) is replaced by its value.
	 */
	@Label("Replacing configuration variables (aliases)")
	@SideEffectFree
	@RequiresOperation(FunctionOperations.ADMINISTRATION)
	public static String resolveAlias(@Mandatory Object text) {
		return AliasManager.getInstance().replace(asString(text));
	}

	/**
	 * Returns the named configuration object of the running application. Either a service
	 * configuration or a general configuration object can be requested.
	 *
	 * <p>
	 * Services are configured in the XML application configuration at
	 * <code>application/services/config</code>. <code>appConfig(service: "my.Service")</code>
	 * provides the configuration object for the service <code>my.Service</code>, which is defined in
	 * the application configuration at <code>&lt;config service-class="my.Service"&gt;</code>.
	 * </p>
	 *
	 * <p>
	 * General configurations are configured in the XML application configuration under
	 * "<code>application/configs/config</code>".
	 * </p>
	 *
	 * <p>
	 * Either the parameter <code>service</code> or <code>config</code> must be specified, but not
	 * both.
	 * </p>
	 *
	 * <p>
	 * <b>Versioning the persistence layer</b>
	 * </p>
	 *
	 * <pre>appConfig(service: "com.top_logic.knowledge.service.KnowledgeBaseFactory")
	 *    ["knowledge-bases"]["Default"]["disable-versioning"]</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>false</code>
	 * </p>
	 *
	 * <p>
	 * Whether versioning is switched off globally in the persistence layer.
	 * </p>
	 *
	 * <p>
	 * <b>The login page of the application</b>
	 * </p>
	 *
	 * <pre>appConfig(config: "com.top_logic.base.accesscontrol.ApplicationPages$Config")
	 *   ["loginPage"]</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>"/login.jsp"</code>
	 * </p>
	 *
	 * <p>
	 * The configured login page of the application.
	 * </p>
	 *
	 * @param service
	 *        Name of the service. Type: Character string.
	 * @param config
	 *        Name of the configuration object. Type: Character string.
	 * @return Either the service configuration or the general configuration object with a given name.
	 */
	@Label("Application configuration")
	@SideEffectFree
	@RequiresOperation(FunctionOperations.ADMINISTRATION)
	@Unfiltered
	public static ConfigurationItem appConfig(Object service, Object config) {
		if ((service == null) == (config == null)) {
			throw new TopLogicException(I18NConstants.ERROR_EITHER_SERVICE_OR_CONFIG);
		}
		if (config != null) {
			return ApplicationConfig.getInstance().getConfig(configurationType(config, ConfigurationItem.class));
		}
		Class<? extends ManagedClass> serviceClass = configurationType(service, ManagedClass.class);
		try {
			return ApplicationConfig.getInstance().getServiceConfiguration(serviceClass);
		} catch (ConfigurationException ex) {
			throw new TopLogicException(I18NConstants.ERROR_ACCESS_TO_CONFIGURATION_FAILED__NAME_MSG
				.fill(asString(service), ExceptionUtil.reasonKey(ex)), ex);
		}
	}

	private static <T> Class<? extends T> configurationType(Object name, Class<T> expected) {
		String className = asString(name);
		try {
			return Class.forName(className).asSubclass(expected);
		} catch (ClassNotFoundException ex) {
			throw new TopLogicException(I18NConstants.ERROR_NO_SUCH_CONFIGURATION_TYPE__NAME.fill(className), ex);
		} catch (ClassCastException ex) {
			throw new TopLogicException(I18NConstants.ERROR_INVALID_CONFIGURATION_TYPE__NAME_EXPECTED
				.fill(className, expected.getName()), ex);
		}
	}

	/**
	 * Returns the XML configuration of the database schema.
	 *
	 * <p>
	 * <b>The names of all table types</b>
	 * </p>
	 *
	 * <pre>dbConfig()["meta-objects"]["metaobjects"].keySet()</pre>
	 *
	 * <p>
	 * <b>Output:</b> Set of (logical) table names.
	 * </p>
	 *
	 * @return The configuration of the database schema. The configuration type of the result is
	 *         <code>com.top_logic.basic.db.schema.setup.config.SchemaConfiguration</code>. Type:
	 *         Configuration object.
	 */
	@Label("Database schema")
	@SideEffectFree
	@Unfiltered
	public static Object dbConfig() {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		ConnectionPool pool = KBUtils.getConnectionPool(kb);
		PooledConnection connection = pool.borrowReadConnection();
		try {
			return KBSchemaUtil.loadSchema(connection, kb.getName());
		} finally {
			pool.releaseReadConnection(connection);
		}
	}

}
