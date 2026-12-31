/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mail;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Hidden;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.config.constraint.impl.Positive;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.service.signin.PersonalConnectionPool;
import com.top_logic.service.signin.ServiceSignIn;
import com.top_logic.service.signin.ServiceSignInService;
import com.top_logic.service.signin.SignInRequiredException;
import com.top_logic.service.signin.SignInTarget;

/**
 * The mail providers whose mailboxes the AI agents can use for the persons they work for.
 *
 * <p>
 * An administrator sets up the providers. Each person signs in with their own account, in the chat or in
 * the list of connected applications of their account settings. An agent reaches the mailboxes of the
 * person it works for, and no others.
 * </p>
 */
@ServiceDependencies({
	ServiceSignInService.Module.class,
})
@Label("Mailboxes of persons")
public class MailboxService extends ConfiguredManagedClass<MailboxService.Config<?>> {

	/**
	 * Configuration options for {@link MailboxService}.
	 */
	public interface Config<I extends MailboxService> extends ConfiguredManagedClass.Config<I> {

		/** Configuration property name for {@link #getProviders()}. */
		String PROVIDERS = "providers";

		/** Configuration property name for {@link #getMaxConnections()}. */
		String MAX_CONNECTIONS = "max-connections";

		/** Configuration property name for {@link #getConnectionIdleSeconds()}. */
		String CONNECTION_IDLE_SECONDS = "connection-idle-seconds";

		/**
		 * The mail providers at which persons can sign in.
		 */
		@Name(PROVIDERS)
		@Key(MailProvider.Config.NAME_ATTRIBUTE)
		@EntryTag("provider")
		Map<String, MailProvider.Config> getProviders();

		/**
		 * The highest number of mailboxes that are open at the same time.
		 *
		 * <p>
		 * When all are open, the one that was not used for the longest time closes for another one. When
		 * all of them are in use right now, the other one is refused.
		 * </p>
		 */
		@Name(MAX_CONNECTIONS)
		@Hidden
		@IntDefault(100)
		@Constraint(Positive.class)
		int getMaxConnections();

		/**
		 * The time in seconds after which a mailbox closes when nobody uses it.
		 */
		@Name(CONNECTION_IDLE_SECONDS)
		@Hidden
		@IntDefault(300)
		@Constraint(Positive.class)
		int getConnectionIdleSeconds();

	}

	private final Map<String, MailProvider> _providers = new LinkedHashMap<>();

	private final PersonalConnectionPool<MailboxConnection> _connections;

	/**
	 * Creates a {@link MailboxService} from configuration.
	 */
	public MailboxService(InstantiationContext context, Config<?> config) {
		super(context, config);
		_connections =
			new PersonalConnectionPool<>("mailboxes", config.getMaxConnections(), config.getConnectionIdleSeconds());
		for (MailProvider.Config provider : config.getProviders().values()) {
			MailProvider created = new MailProvider(context, provider, _connections);
			if (created.isSetUp()) {
				_providers.put(created.name(), created);
			}
		}
	}

	/**
	 * The running instance.
	 */
	public static MailboxService getInstance() {
		return Module.INSTANCE.getImplementationInstance();
	}

	@Override
	protected void startUp() {
		super.startUp();
		List<MailProvider> registered = new ArrayList<>();
		try {
			for (MailProvider provider : _providers.values()) {
				ServiceSignInService.getInstance().register(provider);
				registered.add(provider);
			}
		} catch (RuntimeException | Error ex) {
			// The start fails, so nothing removes the services later.
			registered.forEach(ServiceSignInService.getInstance()::unregister);
			throw ex;
		}
		_connections.start();
	}

	@Override
	protected void shutDown() {
		_providers.values().forEach(ServiceSignInService.getInstance()::unregister);
		_connections.stop();
		super.shutDown();
	}

	/**
	 * Whether there is a provider at which a person can sign in.
	 */
	public boolean hasProviders() {
		return !_providers.isEmpty();
	}

	/** The providers that are set up. */
	Collection<MailProvider> providers() {
		return _providers.values();
	}

	/** The provider of the given name, <code>null</code> if there is none. */
	MailProvider provider(String name) {
		return _providers.get(name);
	}

	/**
	 * The mailboxes the given person can use: those of the sign-ins that can be decrypted.
	 *
	 * @throws ServiceSignInService.KeyUnavailableException
	 *         If the key of the sign-ins is not available: then it cannot be said.
	 */
	List<Mailbox> mailboxes(Person person) {
		return mailboxes(person, true);
	}

	/** The mailboxes of the given person whose sign-in is usable, or those whose sign-in is not. */
	private List<Mailbox> mailboxes(Person person, boolean usable) {
		ServiceSignInService signIns = ServiceSignInService.getInstance();
		List<Mailbox> result = new ArrayList<>();
		for (MailProvider provider : _providers.values()) {
			for (ServiceSignIn signIn : signIns.getSignIns(person, provider.name())) {
				String account = signIn.getAccount();
				if (signIns.isUsable(person, SignInTarget.of(provider, account)) == usable) {
					result.add(new Mailbox(provider, account, account));
				}
			}
		}
		return result.stream().map(mailbox -> isUnique(mailbox, result) ? mailbox
			: new Mailbox(mailbox.provider(), mailbox.account(), mailbox.provider().name() + ":" + mailbox.account()))
			.toList();
	}

	private static boolean isUnique(Mailbox mailbox, List<Mailbox> all) {
		return all.stream().filter(other -> other.account().equalsIgnoreCase(mailbox.account())).count() == 1;
	}

	/**
	 * The mailbox of the given person an agent means.
	 *
	 * @param name
	 *        The {@link Mailbox#name() name} of a mailbox or of a provider, <code>null</code> for the only
	 *        one.
	 * @throws SignInRequiredException
	 *         If the person has to sign in first. For a mailbox whose stored sign-in cannot be
	 *         decrypted, it names the account.
	 * @throws MailFailure
	 *         If the name fits no mailbox or several.
	 */
	Mailbox resolve(Person person, String name) {
		List<Mailbox> all = mailboxes(person);
		List<Mailbox> matches = all;
		if (name != null && !name.isBlank()) {
			String wanted = name.strip();
			matches = named(all, wanted);
			MailProvider provider = _providers.get(wanted);
			if (matches.isEmpty() && provider != null) {
				matches = all.stream().filter(mailbox -> mailbox.provider() == provider).toList();
				if (matches.isEmpty()) {
					throw signInRequired(provider, mailboxes(person, false).stream()
						.filter(mailbox -> mailbox.provider() == provider).toList());
				}
			}
			if (matches.isEmpty()) {
				List<Mailbox> unreadable = named(mailboxes(person, false), wanted);
				if (unreadable.size() == 1) {
					throw signInRequired(unreadable.get(0).provider(), unreadable);
				}
				throw new MailFailure("The user is not signed in with a mailbox \"" + wanted + "\". " + choice(all));
			}
		} else if (all.isEmpty()) {
			List<Mailbox> unreadable = mailboxes(person, false);
			if (unreadable.size() == 1) {
				throw signInRequired(unreadable.get(0).provider(), unreadable);
			}
			if (_providers.size() == 1) {
				throw signInRequired(_providers.values().iterator().next(), unreadable);
			}
		}
		if (matches.size() != 1) {
			throw new MailFailure(all.isEmpty() ? choice(all)
				: "The user has several mailboxes. Name one in 'mailbox'. " + choice(matches));
		}
		return matches.get(0);
	}

	private static List<Mailbox> named(List<Mailbox> mailboxes, String name) {
		return mailboxes.stream()
			.filter(mailbox -> mailbox.name().equalsIgnoreCase(name) || mailbox.account().equalsIgnoreCase(name))
			.toList();
	}

	/** Asks for a sign-in at the given provider, with the account of the only unreadable one there. */
	private static SignInRequiredException signInRequired(MailProvider provider, List<Mailbox> unreadable) {
		return new SignInRequiredException(provider.name(), unreadable.size() == 1 ? unreadable.get(0).account() : null,
			false);
	}

	/** What the agent can pass as mailbox. */
	private String choice(List<Mailbox> mailboxes) {
		if (mailboxes.isEmpty()) {
			return "The user is not signed in with any mailbox. Ask at which provider the mailbox is, and call again with "
				+ "the name of the provider as 'mailbox', the user is then asked to sign in: "
				+ String.join(", ", _providers.keySet());
		}
		return "Mailboxes: " + mailboxes.stream().map(Mailbox::name).collect(Collectors.joining(", "));
	}

	/**
	 * Module of {@link MailboxService}.
	 */
	public static final class Module extends TypedRuntimeModule<MailboxService> {

		/** Singleton instance. */
		public static final Module INSTANCE = new Module();

		@Override
		public Class<MailboxService> getImplementation() {
			return MailboxService.class;
		}

	}

}
