/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker.trac;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.tracker.AbstractTrackerProviderType;
import com.top_logic.tracker.TrackerConnectionSettings;
import com.top_logic.tracker.TrackerProvider;
import com.top_logic.tracker.TrackerProviderType;

/**
 * {@link TrackerProviderType} of Trac: the URL of a connection is the one of a Trac environment
 * whose XML-RPC interface (plugin <i>TracXMLRPC</i>) answers below {@code login/rpc}. A place is a
 * component of the Trac, its issues are the tickets of the component.
 *
 * <p>
 * A connection has a user name and its password, sent by HTTP basic authentication. The user needs
 * the permission {@code XML_RPC} and the permissions on the tickets: {@code TICKET_VIEW},
 * {@code TICKET_CREATE}, {@code TICKET_APPEND} (comments and attachments), {@code TICKET_MODIFY}, and
 * what the workflow requires for closing a ticket.
 * </p>
 *
 * @see TracProvider
 */
public class TracProviderType extends AbstractTrackerProviderType<TracProviderType.Config<?>> {

	/**
	 * Configuration options for {@link TracProviderType}.
	 */
	public interface Config<I extends TracProviderType> extends AbstractTrackerProviderType.Config<I> {
		// No additional properties.
	}

	/**
	 * The {@link #getName() name} the type is registered under in the configuration of
	 * {@code tl-tracker-trac}.
	 */
	public static final String NAME = "trac";

	/**
	 * Creates a {@link TracProviderType} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public TracProviderType(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	public ResKey getLabel() {
		return I18NConstants.TRAC;
	}

	/**
	 * Trac authenticates a user name with its password.
	 */
	@Override
	public boolean usesUser() {
		return true;
	}

	@Override
	public TrackerProvider createProvider(TrackerConnectionSettings settings) {
		return new TracProvider(settings, timeout());
	}

}
