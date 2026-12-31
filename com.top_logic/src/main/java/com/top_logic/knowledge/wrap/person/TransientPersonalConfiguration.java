/*
 * SPDX-FileCopyrightText: 2007 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.wrap.person;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.Logger;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBaseException;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.layout.LayoutContext;
import com.top_logic.util.TLContext;

/**
 * This class is stored at the {@link TLContext} and made persistent when the user logs out.
 * 
 * <p>
 * The configuration is a copy of the settings stored for the person. Storing it writes only the
 * settings that were {@link #setValue(String, Object) set or removed} in this copy. All other
 * settings stay as they are stored, because another session of the same person may have changed them
 * in the meantime.
 * </p>
 * 
 * @author <a href="mailto:kha@top-logic.com">kha</a>
 */
public class TransientPersonalConfiguration implements PersonalConfiguration {

	private Person _person;

	private final ConcurrentHashMap<String, Object> _storage;

	/**
	 * The settings changed since they were loaded or stored, an empty value for a removed one.
	 */
	private final ConcurrentHashMap<String, Optional<Object>> _changes = new ConcurrentHashMap<>();

	/**
	 * Whether {@link #prepareStorage(TLSubSessionContext)} must be called at logout even without a
	 * change.
	 */
	private volatile boolean _prepareAlways;

	/**
	 * Create a new {@link TransientPersonalConfiguration} with default size.
	 */
    public TransientPersonalConfiguration() {
		this(Collections.emptyMap());
    }

    /**
	 * Create a new {@link TransientPersonalConfiguration} as copy from a Map.
	 * 
	 * <p>
	 * The given settings are the initial state of the configuration, they do not count as changes.
	 * </p>
	 */
	public TransientPersonalConfiguration(Map<String, Object> copyFrom) {
		_storage = new ConcurrentHashMap<>(copyFrom);
		_prepareAlways = getStartPageAutomatism();
    }

	/**
	 * Whether there are pending transient changes not yet stored, or the start page has to be
	 * determined when the user logs out.
	 * 
	 * @see #getStartPageAutomatism()
	 */
	public boolean isModified() {
		return _prepareAlways || !_changes.isEmpty();
	}

    @Override
	public synchronized void setValue(String aKey, Object aValue) {
		Object former = aValue == null ? _storage.remove(aKey) : _storage.put(aKey, aValue);
		if (!Objects.equals(aValue, former)) {
			_changes.put(aKey, Optional.ofNullable(aValue));
		}
    }

    @Override
	public Object getValue(String aKey) {
		return _storage.get(aKey);
    }
    
	/**
	 * Stores the changes of this {@link TransientPersonalConfiguration} to the persistence.
	 * 
	 * <p>
	 * If another session stores the configuration of the same person at the same time, storing is
	 * repeated with the configuration stored by the other session. If this fails finally, the error is
	 * logged and the changes stay pending.
	 * </p>
	 * 
	 * <p>
	 * The configuration of the {@link PersonManager#isAnonymous(Person) anonymous account} is never
	 * stored: all visitors that did not log in share this account, so the settings of one visitor
	 * must not become the settings of all others. Such a configuration keeps its pending changes.
	 * </p>
	 */
	public void storeConfiguration(TLSubSessionContext subSession) {
		if (!isModified()) {
			return;
		}

		if (PersonManager.getManager().isAnonymous(_person)) {
			return;
		}

		// Note: At least in tests it may happen that an account is deleted before its session
		// has been logged out.
		if (_person == null || !_person.isAlive()) {
			return;
		}
		prepareStorageInternal(subSession);

		Map<String, Optional<Object>> changes = new HashMap<>(_changes);
		boolean hasNewValues = changes.values().stream().anyMatch(Optional::isPresent);
		try {
			PersonalConfigurationWrapper.updatePersonalConfiguration(_person,
				I18NConstants.STORED_PERSONAL_CONFIGURATION, hasNewValues,
				wrapper -> storeValues(wrapper, subSession));
		} catch (KnowledgeBaseException kx) {
			Logger.error("Failed to commit PersonalConfiguration", kx, TransientPersonalConfiguration.class);
			return;
		}

		// A setting changed again while storing stays pending.
		changes.forEach(_changes::remove);
	}

	private void prepareStorageInternal(TLSubSessionContext context) {
		storeWindowState(context);
		prepareStorage(context);
	}

	/**
	 * Adds the state of the window of the given sub-session.
	 */
	private void storeWindowState(TLSubSessionContext context) {
		LayoutContext window = context.getLayoutContext();
		if (window == null) {
			return;
		}
		try {
			window.updatePersonalConfiguration(this);
		} catch (RuntimeException exception) {
			throw new RuntimeException("Failed to store the state of the window on logout: "
				+ exception.getMessage(), exception);
		}
	}

	/**
	 * Hook for extending the information to be stored in the personal configuration.
	 * <p>
	 * This will be called before checking whether there are changes to store.
	 * </p>
	 * 
	 * @param context
	 *        The context we currently live in, must not be <code>null</code>.
	 */
	protected void prepareStorage(TLSubSessionContext context) {
		// hook for subclasses
	}

	/**
	 * Writes the settings changed in this configuration to the given persistent configuration.
	 * 
	 * <p>
	 * Allow subclasses to add extra values to store here. A subclass must not assume that the given
	 * configuration is empty: It holds all settings stored before. A setting that must no longer be
	 * stored has to be removed by setting it to <code>null</code>.
	 * </p>
	 * 
	 * <p>
	 * The method is called again with another object, if storing has to be repeated because of a
	 * concurrent change.
	 * </p>
	 * 
	 * @param aWrapper
	 *        The persistent configuration of the person.
	 * @param context
	 *        The current {@link TLSubSessionContext} is passed explicitly per parameter, as it
	 *        cannot be retrieved via {@link TLContext#getContext()}, as the session has already
	 *        been invalidated.
	 */
	protected void storeValues(PersonalConfigurationWrapper aWrapper, TLSubSessionContext context) {
		for (Map.Entry<String, Optional<Object>> theEntry : _changes.entrySet()) {
			String theKey = theEntry.getKey();
            if (theKey.length() <= AbstractFlexDataManager.MAX_ATTRIBUTE_NAME_LENGTH) {
            	aWrapper.setValue(theKey, theEntry.getValue().orElse(null));
            }
            else {
            	Logger.warn("PersonalConfiguration for " + theKey + " could not be stored, key to long", this);
            }
        }
    }

	/**
	 * Initializes this personal configuration with the person it is created for.
	 * 
	 * @param person
	 *        {@link Person} this {@link TransientPersonalConfiguration} is responsible for.
	 * @param persistentConfig
	 *        Current {@link PersonalConfigurationWrapper} for the given {@link Person}.
	 */
	public void init(Person person, PersonalConfigurationWrapper persistentConfig) {
		if (_person != null && !_person.equals(person)) {
			throw new IllegalStateException("Must not initialize person twice.");
		}
		_person = person;
		if (persistentConfig == null) {
			return;
		}
		_storage.clear();
		_changes.clear();
		try {
			for (String attributeName : persistentConfig.tHandle().getAllAttributeNames()) {
				if (KBUtils.KA_SYSTEM_ATTRIBUTES.contains(attributeName)) {
					// ignore system attributes.
					continue;
				}
				Object value = persistentConfig.getValue(attributeName);
				if (value == null) {
					// Null values are not supported by ConcurrentHashMap. Moreover null means "no
					// personal configuration entry".
					continue;
				}
				_storage.put(attributeName, value);
			}
		} catch (Exception ex) {
			Logger.error("Failed to clone values from persistent personal configuration", ex,
				TransientPersonalConfiguration.class);
		}
		_prepareAlways = getStartPageAutomatism();
	}

}
