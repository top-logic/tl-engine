/*
 * SPDX-FileCopyrightText: 2005 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.wrap.person;

import java.util.Iterator;
import java.util.List;
import java.util.function.Consumer;

import com.top_logic.basic.Logger;
import com.top_logic.basic.util.ExponentialBackoff;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.retry.Retry;
import com.top_logic.basic.util.retry.RetryResult;
import com.top_logic.knowledge.objects.KnowledgeAssociation;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.AssociationQuery;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.KnowledgeBaseException;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.db2.AssociationSetQuery;
import com.top_logic.knowledge.wrap.AbstractWrapper;
import com.top_logic.knowledge.wrap.WrapperFactory;
import com.top_logic.tool.boundsec.wrap.AbstractBoundWrapper;
import com.top_logic.util.TLContext;

/**
 * This is the Persistent copy of the {@link TransientPersonalConfiguration}.
 * 
 * @author    <a href=mailto:fma@top-logic.com>fma</a>
 */
public class PersonalConfigurationWrapper extends AbstractBoundWrapper implements PersonalConfiguration {

	/**
	 * The name of the {@link KnowledgeAssociation} between a {@link Person} and its
	 * {@link PersonalConfiguration}. It has a unique index over its source.
	 */
	public static final String HAS_CONFIGURATION = "hasPersonalConfiguration";
    
	/**
	 * Outgoing {@link AssociationSetQuery} for the association holding the
	 * {@link PersonalConfiguration} of a {@link Person}.
	 */
	public static final AssociationSetQuery<KnowledgeAssociation> PERSONAL_CONFIG_ASSOCIATION_QUERY =
		AssociationQuery.createOutgoingQuery(HAS_CONFIGURATION, HAS_CONFIGURATION);

    /**
     * KO wrapper by this class
     */
    public static final String OBJECT_NAME = "PersonalConfiguration";

	/** How often storing a configuration is tried, if other sessions store it at the same time. */
	private static final int MAX_ATTEMPTS = 10;

	/** Upper limit in milliseconds of the random pause after the first failed attempt. */
	private static final double INITIAL_PAUSE = 50;

	private static final double PAUSE_FACTOR = 1.5;

	/** Upper limit in milliseconds of the random pause between two attempts. */
	private static final double MAX_PAUSE = 1000;

    /**
     * Only needed for {@link WrapperFactory}.
     */
    public PersonalConfigurationWrapper(KnowledgeObject ko) {
        super(ko);
    }

	/**
	 * Reads the entry from the {@link #tGetData(String) storage} of this object.
	 */
	@Override
	public Object getValue(String aKey) {
		return tGetData(aKey);
	}

	/**
	 * Writes the entry to the {@link #tSetData(String, Object) storage} of this object.
	 */
	@Override
	public void setValue(String aName, Object aValue) {
		tSetData(aName, aValue);
	}

    /**
     *  NOTE: Use the {@link TLContext#getPersonalConfiguration()} to get/set individual information 
     *        of the current user! For futher information ask KHA.
     *  
     * returns the personal configuration belonging to the given person. If none exists, null is returned
     * 
     * @param aPerson the Person to get the configuartion object for
     * @return the configuration object of the given person or null.
     */
    public static PersonalConfigurationWrapper getPersonalConfiguration(Person aPerson) {
		try {
			Iterator<PersonalConfigurationWrapper> iter = AbstractWrapper
				.resolveWrappersTyped(aPerson, PERSONAL_CONFIG_ASSOCIATION_QUERY, PersonalConfigurationWrapper.class)
				.iterator();
			if (iter.hasNext()) {
				PersonalConfigurationWrapper persConf = iter.next();
                if(iter.hasNext()) {
                    Logger.warn("There are at least two PersonalConfigurations for "+aPerson+" in the KnowledgeBase.",PersonalConfigurationWrapper.class);
                }
				return persConf;
            }
        }
        catch(Exception e){
            Logger.warn("Problem getting peronal configuration for "+aPerson, e, PersonalConfigurationWrapper.class);
        }
        return null;
    }

	/**
	 * Changes the stored personal configuration of the given person in a transaction of its own.
	 * 
	 * <p>
	 * There is at most one configuration for each person. If another session or another cluster node
	 * creates or changes the configuration at the same time, the transaction is repeated with the
	 * configuration that is stored then.
	 * </p>
	 * 
	 * <p>
	 * Nothing happens, if the person has been deleted.
	 * </p>
	 * 
	 * @param person
	 *        The person whose configuration is changed.
	 * @param message
	 *        The commit message.
	 * @param create
	 *        Whether to create a missing configuration. If not, nothing happens for a person without
	 *        configuration.
	 * @param update
	 *        The change of the configuration. It is called again for each attempt and must therefore
	 *        have no other effect than changing the given configuration.
	 * @throws KnowledgeBaseException
	 *         If the change could not be committed, even after repeating it.
	 */
	public static void updatePersonalConfiguration(Person person, ResKey message, boolean create,
			Consumer<? super PersonalConfigurationWrapper> update) throws KnowledgeBaseException {
		RetryResult<Void, List<KnowledgeBaseException>> result = Retry.retry(MAX_ATTEMPTS,
			new ExponentialBackoff(INITIAL_PAUSE, PAUSE_FACTOR, MAX_PAUSE),
			() -> tryUpdate(person, message, create, update));
		if (!result.isSuccess()) {
			List<KnowledgeBaseException> failures = result.getReason();
			throw new KnowledgeBaseException("Storing the personal configuration of '" + person + "' failed after "
				+ MAX_ATTEMPTS + " attempts.", failures.get(failures.size() - 1));
		}
	}

	private static RetryResult<Void, KnowledgeBaseException> tryUpdate(Person person, ResKey message, boolean create,
			Consumer<? super PersonalConfigurationWrapper> update) {
		try {
			// Make visible what other sessions have stored in the meantime.
			HistoryUtils.updateSessionRevision(person.tKnowledgeBase().getHistoryManager());
			if (!person.tValid()) {
				return RetryResult.createSuccess();
			}
			try (Transaction tx = person.tKnowledgeBase().beginTransaction(message)) {
				PersonalConfigurationWrapper configuration =
					create ? createPersonalConfiguration(person) : getPersonalConfiguration(person);
				if (configuration != null) {
					update.accept(configuration);
				}
				tx.commit();
			}
			return RetryResult.createSuccess();
		} catch (KnowledgeBaseException ex) {
			return RetryResult.createFailure(ex);
		}
	}

	/**
	 * The {@link PersonalConfigurationWrapper} of the given person, a new one, if there is none.
	 * 
	 * <p>
	 * Must be called in a {@link Transaction}. Its {@link Transaction#commit() commit} fails, if
	 * another transaction has created a configuration for the same person at the same time, see
	 * {@link #updatePersonalConfiguration(Person, ResKey, boolean, Consumer)}.
	 * </p>
	 * 
	 * @return Never <code>null</code>.
	 */
	public static PersonalConfigurationWrapper createPersonalConfiguration(Person aPerson) {
		PersonalConfigurationWrapper existing = getPersonalConfiguration(aPerson);
		if (existing != null) {
			return existing;
		}
		KnowledgeBase kb = aPerson.tKnowledgeBase();
		KnowledgeObject ko = kb.createKnowledgeObject(OBJECT_NAME);
		kb.createAssociation(aPerson.tHandle(), ko, HAS_CONFIGURATION);
		return (PersonalConfigurationWrapper) WrapperFactory.getWrapper(ko);
	}
}
