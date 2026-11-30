/*
 * SPDX-FileCopyrightText: 2000 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.wrap.person;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.TimeZone;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.base.security.device.interfaces.AuthenticationDevice;
import com.top_logic.base.security.util.Password;
import com.top_logic.base.user.UserInterface;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.Logger;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.TLID;
import com.top_logic.basic.col.Filter;
import com.top_logic.basic.config.ConfigUtil;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.basic.util.ResKey;
import com.top_logic.dob.NamedValues;
import com.top_logic.dsa.DataAccessProxy;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.HistoryManager;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.db2.DBKnowledgeBase;
import com.top_logic.knowledge.util.ItemByNameCache;
import com.top_logic.knowledge.wrap.AbstractWrapper;
import com.top_logic.knowledge.wrap.WrapperFactory;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLType;
import com.top_logic.model.core.Author;
import com.top_logic.model.provider.DefaultCountryDefault;
import com.top_logic.model.provider.DefaultLocaleDefault;
import com.top_logic.model.provider.UserTimeZoneDefault;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.wrap.AbstractBoundWrapper;
import com.top_logic.tool.boundsec.wrap.Group;
import com.top_logic.tool.boundsec.wrap.GroupMember;
import com.top_logic.util.Country;
import com.top_logic.util.Utils;
import com.top_logic.util.error.TopLogicException;

/**
 * Wrapper for {@link com.top_logic.knowledge.objects.KnowledgeObject KnowledgeObjects} of
 * type Person.
 *
 * @author <a href="mailto:tsa@top-logic.com">Theo Sattler</a>
 */
@Label("account")
public class Person extends AbstractBoundWrapper implements Author, GroupMember {

	/**
     * Type of KO as defined by KBMeta.xml
     */
    public static final String OBJECT_NAME = "Person";

	/**
	 * Attribute to identify a person who is registered as restricted user, i.e. a user who can do
	 * nothing but read in the application
	 */
	public static final String RESTRICTED_USER = "restrictedUser";

	/**
	 * @see #getAuthenticationDeviceID()
	 **/
	public static final String AUTHENTICATION_DEVICE_ID = "authDeviceID";

	/** The attribute "locale". */
	public static final String LOCALE = "locale";

	/** The attribute "language". */
	public static final String LANGUAGE_ATTR = "language";

	/** The attribute "country". */
	public static final String COUNTRY_ATTR = "country";

	/** The attribute "admin" of type {@link #PERSON_TYPE}. */
	public static final String ADMIN_ATTR = "admin";

	/**
	 * The attribute "mfaSecret" of type {@link #PERSON_TYPE}.
	 * 
	 * <p>
	 * The value is a secret that is used to enable multi-factor-authentication for the user.
	 * </p>
	 */
	public static final String MFA_SECRET_ATTR = "mfaSecret";

	/**
	 * The attribute "mfaRequirement" of type {@link #PERSON_TYPE}.
	 */
	public static final String MFA_REQUIREMENT_ATTR = "mfaRequirement";

	/**
	 * The attribute "locked" of type {@link #PERSON_TYPE}.
	 * 
	 * @see #isLocked()
	 */
	public static final String LOCKED_ATTR = "locked";

	/**
	 * The attribute "agentAccount" of type {@link #PERSON_TYPE}.
	 *
	 * @see #isAgentAccount()
	 */
	public static final String AGENT_ACCOUNT_ATTR = "agentAccount";

	/**
	 * The attribute "responsiblePerson" of type {@link #PERSON_TYPE}: the person who is responsible
	 * for an {@link #isAgentAccount() agent account}.
	 */
	public static final String RESPONSIBLE_PERSON_ATTR = "responsiblePerson";

	/** Full qualified name of the {@link TLType} of a {@link Person}. */
	public static final String PERSON_TYPE = "tl.accounts:Person";

	private static volatile ItemByNameCache<String> BY_NAME_CACHE;

	/**
	 * Resolves {@link #PERSON_TYPE}.
	 * 
	 * @implNote Casts result of {@link TLModelUtil#resolveQualifiedName(String)} to
	 *           {@link TLStructuredType}. Potential {@link ConfigurationException} are wrapped into
	 *           {@link ConfigurationError}.
	 * 
	 * @return The {@link TLStructuredType} representing the {@link Person}s.
	 * 
	 * @throws ConfigurationError
	 *         iff {@link #PERSON_TYPE} could not be resolved.
	 */
	public static TLStructuredType getPersonType() throws ConfigurationError {
		return (TLStructuredType) TLModelUtil.resolveQualifiedName(PERSON_TYPE);
	}

    /** Attribute indicating whether the person has been notified about his unused account. */
    public static final String ATTR_UNUSED_NOTIFIED = "unusedNotified";

    /**
     * Caches the representative group for this person.
     * 
     * The representative group of a person may never change,
     * therefore it can be cached here.
     */
    private Group representativeGroup = null;
    
	/**
	 * A filter which accepts exactly the persons, which are declared as restricted user.
	 * 
	 * @see #isRestrictedUser()
	 */
    public static final Filter<Person> RESTRICTED_USER_FILTER = new Filter<>() {

		@Override
		public boolean accept(Person aPerson) {
			return aPerson != null && aPerson.isRestrictedUser().booleanValue();
		}
	};

	/**
	 * A filter which accepts exactly the persons, which are NOT declared as restricted user.
	 * 
	 * @see #isRestrictedUser()
	 */
	public static final Filter<Person> FULL_USER_FILTER = new Filter<>() {

		@Override
		public boolean accept(Person aPerson) {
			return aPerson != null && !aPerson.isRestrictedUser().booleanValue();
		}
	};

    /**
     * Ctor to be used ONLY by {@link WrapperFactory}.
     * 
     * @param ko   a {@link KnowledgeObject} of type Ticket
     */
    public Person(KnowledgeObject ko) {
        super(ko);
    }
    
    /* (non-Javadoc)
     * @see com.top_logic.knowledge.wrap.Wrapper#getDAP()
     */
    @Override
	public DataAccessProxy getDAP() {
        return null; //Persons have no DAP
    }
    /* (non-Javadoc)
     * @see com.top_logic.knowledge.wrap.Wrapper#getDSN()
     */
    @Override
	public String getDSN() {
        return null; //Persons have no DSN
    }

	/**
	 * The {@link PersonManager#isAnonymous(Person) anonymous account} cannot be deleted: It
	 * represents all visitors that are not logged in, and every session of such a visitor is
	 * created for it.
	 */
	@Override
	public Optional<ResKey> tDeleteVeto() {
		if (PersonManager.Module.INSTANCE.isActive() && PersonManager.getManager().isAnonymous(this)) {
			return Optional.of(I18NConstants.ERROR_ANONYMOUS_ACCOUNT_CANNOT_BE_DELETED);
		}
		return super.tDeleteVeto();
	}

    /**
	 * Get the {@link TimeZone} of the person.
	 * 
	 * @return the {@link TimeZone} of the person.
	 */
	public TimeZone getTimeZone() {
		String timeZoneData = tGetDataString("timezone");
		if (timeZoneData == null) {
			return TimeZones.defaultUserTimeZone();
		}
		return Utils.parseTimeZone(timeZoneData);
	}

	/**
	 * This method sets the {@link TimeZone} of the person.
	 * 
	 * @param timeZone
	 *        The new {@link TimeZone}
	 */
	public void setTimeZone(TimeZone timeZone) {
		if (timeZone == null) {
			tSetData("timezone", null);
			return;
		}
		tSetData("timezone", Utils.formatTimeZone(timeZone));
	}

	/**
	 * Get the locale of the person.
	 * 
	 * @return the locale of the person.
	 * 
	 * @implNote The {@link Person#tType() type} of a {@link Person} does not exist in tl-core,
	 *           therefore the access must happen over the KB attribute.
	 */
	public Locale getLocale() {
		return Utils.parseLocale(computeLocale());
    }
    
	/**
	 * Computes the String representation of the {@link #getLocale()} based on the
	 * {@link #getLanguage() language} and {@link #getCountry() country} of this {@link Person}.
	 * 
	 * @implNote This is the implementation of the attribute `tl.accounts:Person#locale`.
	 */
	@CalledByReflection
	public final String computeLocale() {
		Locale language = getLanguage();
		Country country = getCountry();
		if (language == null) {
			if (country == null) {
				return null;
			} else {
				return "_" + country.getCode();
			}
		} else {
			if (country == null) {
				return language.getLanguage();
			} else {
				return language.getLanguage() + "_" + country.getCode();
			}
		}
	}

	/**
	 * Access to the attribute {@link #LANGUAGE_ATTR} of type {@link Person}.
	 * 
	 * @implNote The {@link Person#tType() type} of a {@link Person} does not exist in tl-core,
	 *           therefore the access must happen over the KB attribute.
	 */
	public Locale getLanguage() {
		return Utils.parseLocale(tGetDataString(LANGUAGE_ATTR));
	}

	/**
	 * Setter for {@link #getLanguage()}.
	 * 
	 * @implNote The {@link Person#tType() type} of a {@link Person} does not exist in tl-core,
	 *           therefore the access must happen over the KB attribute.
	 */
	public void setLanguage(Locale newValue) {
		tSetData(LANGUAGE_ATTR, Utils.formatLocale(newValue));
	}

	/**
	 * Access to the attribute {@link #COUNTRY_ATTR} of type {@link Person}.
	 * 
	 * @implNote The {@link Person#tType() type} of a {@link Person} does not exist in tl-core,
	 *           therefore the access must happen over the KB attribute.
	 */
	public Country getCountry() {
		String countryString = tGetDataString(COUNTRY_ATTR);
		if (StringServices.isEmpty(countryString)) {
			return null;
		}
		return new Country(countryString);
	}

	/**
	 * Setter for {@link #getCountry()}.
	 * 
	 * @implNote The {@link Person#tType() type} of a {@link Person} does not exist in tl-core,
	 *           therefore the access must happen over the KB attribute.
	 */
	public void setCountry(Country newValue) {
		if (newValue == null) {
			tSetData(COUNTRY_ATTR, null);
		} else {
			tSetData(COUNTRY_ATTR, newValue.getCode());
		}
	}

	/**
	 * Type-safe access to the value of {@link #MFA_SECRET_ATTR}.
	 */
	public Password getMFASecret() {
		String mfaSecret = tGetDataString(MFA_SECRET_ATTR);
		if (StringServices.isEmpty(mfaSecret)) {
			return null;
		}
		return new Password(mfaSecret);
	}

	/**
	 * Setter for {@link #getMFASecret()}.
	 */
	public void setMFASecret(Password secret) {
		if (secret == null) {
			tSetData(MFA_SECRET_ATTR, null);
		} else {
			tSetData(MFA_SECRET_ATTR, secret.getCryptedValue());
		}
	}

	/**
	 * Type-safe access to the value of {@link #MFA_REQUIREMENT_ATTR}.
	 */
	public MfaRequirement getMFARequirement() {
		String mfaRequirement = tGetDataString(MFA_REQUIREMENT_ATTR);
		if (StringServices.isEmpty(mfaRequirement)) {
			return null;
		}
		return ConfigUtil.getEnumConstant(MfaRequirement.class, mfaRequirement);
	}

	/**
	 * Setter for {@link #getMFARequirement()}.
	 */
	public void setMFARequirement(MfaRequirement value) {
		if (value == null) {
			tSetData(MFA_REQUIREMENT_ATTR, null);
		} else {
			tSetData(MFA_REQUIREMENT_ATTR, ConfigUtil.getEnumExternalName(value));
		}
	}

    /**
     * returns a {@link PersonalConfiguration} for this Person
     * 
     * @return the {@link PersonalConfiguration} of this Person or <code>null</code> if none exist
     * 
     * @deprecated use TLContext directly.
     */
    @Deprecated
	public PersonalConfiguration getPersonalConfiguration(){
        return PersonalConfiguration.getPersonalConfiguration();
    }

    /**
	 * The ID of the {@link AuthenticationDevice}, this account can be authenticated with.
	 */
	public String getAuthenticationDeviceID() {
		return tGetDataString(Person.AUTHENTICATION_DEVICE_ID);
    }

	/**
	 * The {@link AuthenticationDevice} responsible for authenticating this {@link Person}.
	 */
	public AuthenticationDevice getAuthenticationDevice() {
		String authDevice = getAuthenticationDeviceID();
		if (StringServices.isEmpty(authDevice)) {
			return null;
		}
		return TLSecurityDeviceManager.getInstance().getAuthenticationDevice(authDevice);
	}

    /**
     * The method which actual copies the data from one user object to another
     * 
     * @return true if at least one difference between copied source and target
     *         attributes was found, false if source and target were equal
     */
	public static boolean copyAnyThingExceptID(NamedValues source, NamedValues target) {
        String[] attrNamesSrc = source.getAttributeNames();
        String[] attrNamesTgt = target.getAttributeNames();
        Object tgtAttribValue = null;
        Object srcAttrbValue = null;
        boolean result = false;
        for (int idx = 0; idx < attrNamesSrc.length; idx++) {
            String attrName = attrNamesSrc[idx];
            if (!attrName.equals(UserInterface.USER_NAME)) {
                try {
                    if (StringServices.contains(attrNamesTgt, attrName)) {
                        tgtAttribValue = target.getAttributeValue(attrName);
                        srcAttrbValue = source.getAttributeValue(attrName);
                        boolean changed = !((tgtAttribValue != null && tgtAttribValue.equals(srcAttrbValue)) || (tgtAttribValue == srcAttrbValue));
                        result = result || changed;
                        if (changed) {
                            target.setAttributeValue(attrName, srcAttrbValue);
                        }
                    }
                } catch (Exception e) {
                    Logger.error("Unexpected Error when copying attribute from current user to backup.", e, Person.class);
                }

            }
        }
        return result;
    }

    /**
     * Get the representative group for this person. 
     * 
     * @return the representative group if it exists, null otherwise
     */
    public Group getRepresentativeGroup() {
        if (this.representativeGroup != null) {
            return this.representativeGroup;
        } else {
            try{
                Collection<Group> definedGroups = Group.getDefinedGroups(this);
                switch (definedGroups.size()) {
                	case 0: 
                	// Once all Persons are supposed to have a rep group, this warning should be enabled.
                	// at the moment there are exceptions such as root, refer the manual
                	// if (theGroup == null){
                	//Logger.warn("Person "+getName()+" found to have no representative group",this);
                	// }
                		break;
					case 1:
						this.representativeGroup = definedGroups.iterator().next();
						break;
					default:
						this.representativeGroup = definedGroups.iterator().next();
						Logger.error("More than one group defined by Person " + this + ": " + definedGroups,
							Person.class);
						break;
                }
                
                return this.representativeGroup;
            } catch (Exception e) {
				Logger.error("Failed to get representative Group for person", e, Person.class);
                return null;
            }
        }
    }

	/**
	 * User information for this account.
	 * 
	 * @return The account information for this account, or <code>null</code> when not available (if
	 *         the contact module is not linked to the application).
	 */
	public UserInterface getUser() {
		return null;
    }

	/**
	 * @see #getUser()
	 */
	public void setUser(UserInterface user) {
		throw new UnsupportedOperationException("No contact module available.");
	}

    /**
     * Return the full name of the person -
     * a formatted String for Username, should be {@code "Title FirstName LastName"}.
     * 
     * If this person is invalid, the method will return "invalid person",
     * if there is no user defined for this person, it'll return the 
     * {@link #getName() name} of this person. If something fails in
     * requesting the name, the method will return "unknown".
     *  
     * @return    The full name of the person as mentioned above.
     */
	public String getFullName() {
		UserInterface user = getUser();
		if (user == null) {
			return getName();
		}

		String title = user.getTitle();
		String first = user.getFirstName();
		String last = user.getName();

		StringBuilder result = new StringBuilder();
		if (!StringServices.isEmpty(title)) {
			result.append(title.trim());
		}

		if (!StringServices.isEmpty(first)) {
			if (result.length() > 0) {
				result.append(' ');
			}
			result.append(first.trim());
		}

		if (!StringServices.isEmpty(last)) {
			if (result.length() > 0) {
				result.append(' ');
			}
			result.append(last.trim());
		}

		if (result.length() == 0) {
			return getName();
        }

		return result.toString();
    }

    /**
     * Can be used to change the {@link AuthenticationDevice} of a person during its
     * lifecycle
     */
	public void setAuthenticationDeviceID(String securityDeviceName) {
		this.tSetData(Person.AUTHENTICATION_DEVICE_ID, securityDeviceName);
    }

    
    /**
     * whether this person still is "alive" which means for this KO
     *         exists an alive user This is true if the user can be read
     *         directly from security. Also returns true if the security system
     *         cannot be reached currently although this person would be in
     *         backup mode then. If however, the security system IS accessible and
     *         it is found that this persons user data has been deleted from
     *         security device, then this person would NOT be alive anymore. It
     *         would be still in backup mode, though.
     */
    public boolean isAlive() {
		return tValid();
    }

	/**
	 * This method determines whether this person is a restricted user, i.e. whether it has
	 * restricted rights due to license reasons.
	 */
	public Boolean isRestrictedUser() {
		Boolean restrictedUser = getBoolean(Person.RESTRICTED_USER);
		if (restrictedUser == null) {
			restrictedUser = Boolean.FALSE;
		}
		return restrictedUser;
	}
	
	/**
	 * Sets the "restricted user" property.
	 * 
	 * @param isRestrictedUser
	 *            must not be <code>null</code>
	 * @return <code>true</code> iff the value of this property changed.
	 */
	public boolean setRestrictedUser(Boolean isRestrictedUser) {
		Boolean currVal = getBoolean(Person.RESTRICTED_USER);

		if (!isRestrictedUser.equals(currVal)) {
			setValue(Person.RESTRICTED_USER, isRestrictedUser);
			return true;
		}
		return false;
	}

	/**
	 * Whether this {@link Person} has any of the given {@link Group}s.
	 */
	public boolean isInAnyGroup(Iterable<? extends Group> groups) {
		for (Group group : groups) {
			if (isInGroup(group)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether this {@link Person} is member of the given {@link Group}.
	 */
	public boolean isInGroup(Group group) {
		return group.containsPerson(this);
	}

	/**
	 * Whether this account is marked as super user.
	 */
	public boolean isAdmin() {
		if (!isAlive()) {
			return false;
		}

		return tGetDataBooleanValue(ADMIN_ATTR);
	}

	/**
	 * @see #isAdmin()
	 */
	public void setAdmin(boolean value) {
		tSetDataBoolean(ADMIN_ATTR, value);
	}

	/**
	 * Whether this account is locked.
	 * 
	 * <p>
	 * A locked account cannot log in, neither interactively nor through an API. Locking an account
	 * ends its running sessions.
	 * </p>
	 * 
	 * @see com.top_logic.base.accesscontrol.Login#checkMayLogIn(Person)
	 */
	public boolean isLocked() {
		return tGetDataBooleanValue(LOCKED_ATTR);
	}

	/**
	 * @see #isLocked()
	 */
	public void setLocked(boolean value) {
		tSetDataBoolean(LOCKED_ATTR, value);
	}

	/**
	 * Whether this account is an agent account: the account of an agent that runs without a person.
	 *
	 * <p>
	 * An agent account never logs in, is never bound to a session and is never the person for whom
	 * a call acts. It is never an administrator. Only an administrator sets or clears the mark.
	 * </p>
	 * 
	 * @see com.top_logic.base.accesscontrol.Login#checkMayLogIn(Person)
	 */
	public boolean isAgentAccount() {
		return tGetDataBooleanValue(AGENT_ACCOUNT_ATTR);
	}

	/**
	 * Create a new {@link Person} in given {@link KnowledgeBase}. This method does <b>NOT</b> check
	 * if such a person already exists! Note: No user object will be created by this method
	 * 
	 * @param kb
	 *        The {@link KnowledgeBase} in which the person is created.
	 * @param userName
	 *        The person (login) name.
	 * @param authenticationDevice
	 *        The device that is used to identify the new person. May be <code>null</code>.
	 * 
	 * @return The created person.
	 */
	public static Person create(KnowledgeBase kb, String userName, AuthenticationDevice authenticationDevice) {
		return create(kb, userName, authenticationDevice, null);
	}

	/**
	 * Creates a new {@link Person} like {@link #create(KnowledgeBase, String, AuthenticationDevice)}
	 * does, and hands the given object to the initialization of its user information, see
	 * {@link PersonManager#initUser(Person, TLObject)}.
	 *
	 * @param kb
	 *        The {@link KnowledgeBase} in which the person is created.
	 * @param userName
	 *        The person (login) name.
	 * @param authenticationDevice
	 *        The device that is used to identify the new person. May be <code>null</code>.
	 * @param initialData
	 *        The object the creator passes for initializing the user information of the new person,
	 *        <code>null</code> for none.
	 *
	 * @return The created person.
	 */
	public static Person create(KnowledgeBase kb, String userName, AuthenticationDevice authenticationDevice,
			TLObject initialData) {
		String name = normalizeName(userName);
		// Account names must match the configured pattern and length (Ticket #29423).
		if (!PersonManager.getManager().validatePersonName(name)) {
			throw new TopLogicException(I18NConstants.ERROR_INVALID_ACCOUNT_NAME__NAME.fill(name));
		}
		// Account names are unique case-insensitively (Ticket #29423).
		if (byName(kb, name) != null) {
			throw new TopLogicException(I18NConstants.ERROR_DUPLICATE_ACCOUNT_NAME__NAME.fill(name));
		}
		KnowledgeObject handle = kb.createKnowledgeObject(OBJECT_NAME);
		handle.setAttributeValue(AbstractWrapper.NAME_ATTRIBUTE, name);
		Person result = handle.getWrapper();
		if (authenticationDevice != null) {
			result.setAuthenticationDeviceID(authenticationDevice.getDeviceID());
			result.setMFARequirement(authenticationDevice.getMFARequirement());
		}
		result.setCountry(DefaultCountryDefault.INSTANCE.defaultCountry());
		result.setLanguage(DefaultLocaleDefault.INSTANCE.defaultLocale());
		result.setTimeZone(UserTimeZoneDefault.INSTANCE.defaultUserTimeZone());

		PersonManager.getManager().initUser(result, initialData);

		return result;
	}

	/**
	 * All {@link Person}s that are known in the system.
	 */
	public static List<Person> all() {
		return all(PersistencyLayer.getKnowledgeBase());
	}

	/**
	 * All {@link Person}s that can be chosen in a selection field: all accounts except the
	 * anonymous one.
	 * 
	 * @see PersonManager#isAnonymous(Person)
	 */
	public static List<Person> allSelectable() {
		PersonManager manager = PersonManager.getManager();
		List<Person> result = all();
		result.removeIf(manager::isAnonymous);
		return result;
	}

	/**
	 * All {@link Person}s that are known in the given {@link KnowledgeBase}.
	 */
	public static List<Person> all(KnowledgeBase kb) {
		Collection<KnowledgeObject> handles = kb.getAllKnowledgeObjects(OBJECT_NAME);
		List<Person> result = new ArrayList<>(handles.size());
		for (KnowledgeObject handle : handles) {
			Person person = handle.getWrapper();
			result.add(person);
		}
		return result;
	}

	/**
	 * Gets the {@link Person} for a given login name.
	 * 
	 * @param kb
	 *        The {@link KnowledgeBase} to look for the {@link Person}.
	 * @param name
	 *        A login name of a {@link Person}.
	 * 
	 * @return The requested account or <code>null</code> if not such account exists.
	 */
	public static Person byName(KnowledgeBase kb, String name) {
		String normalized = normalizeName(name);
		if (kb == getDefaultKnowledgeBase()) {
			return fromCache(kb, normalized);
		}
		if (StringServices.isEmpty(normalized)) {
			return null;
		}

		KnowledgeObject result =
			(KnowledgeObject) kb.getObjectByAttribute(OBJECT_NAME, AbstractWrapper.NAME_ATTRIBUTE, normalized);
		if (result == null) {
			return null;
		}

		return result.getWrapper();
	}

	/**
	 * Gets the {@link Person} for a given login name.
	 * 
	 * @param name
	 *        A login name of a person.
	 * @return The requested account or <code>null</code> if not such account exists.
	 */
	public static Person byName(String name) {
		return fromCache(getDefaultKnowledgeBase(), name);
	}

	/**
	 * All {@link #isAlive() alive} accounts whose {@link #getUser() user data} carry the given
	 * e-mail address.
	 *
	 * <p>
	 * Addresses are compared ignoring case and leading and trailing whitespace.
	 * </p>
	 *
	 * @param email
	 *        The e-mail address to look for, may be {@code null}.
	 * @return The accounts with the given address, an empty list if the address is {@code null}
	 *         or empty.
	 *
	 * @see UserInterface#getEMail()
	 */
	public static List<Person> allByEMail(String email) {
		String expected = StringServices.nonEmpty(email == null ? null : email.strip());
		if (expected == null) {
			return new ArrayList<>();
		}
		List<Person> result = new ArrayList<>();
		for (Person account : all()) {
			if (!account.isAlive()) {
				continue;
			}
			UserInterface user = account.getUser();
			if (user == null) {
				continue;
			}
			String accountEMail = user.getEMail();
			if (accountEMail != null && expected.equalsIgnoreCase(accountEMail.strip())) {
				result.add(account);
			}
		}
		return result;
	}

	/**
	 * Normalizes an account (login) name for storage and lookup: strips leading and trailing
	 * whitespace while preserving the case (Ticket #29423). {@code null} is passed through.
	 *
	 * @param name
	 *        The raw name, may be {@code null}.
	 * @return The trimmed name, or {@code null} if the argument was {@code null}.
	 */
	public static String normalizeName(String name) {
		return name == null ? null : name.strip();
	}

	private static Person fromCache(KnowledgeBase defaultKB, String name) {
		String normalized = normalizeName(name);
		if (StringServices.isEmpty(normalized)) {
			return null;
		}

		KnowledgeItem cachedPerson = getOrInstallByNameCache(defaultKB).lookup(normalized);
		if (cachedPerson == null) {
			return null;
		}
		return cachedPerson.getWrapper();
	}

	private static ItemByNameCache<String> getOrInstallByNameCache(KnowledgeBase defaultKB) {
		ItemByNameCache<String> byNameCache = BY_NAME_CACHE;
		if (byNameCache == null || byNameCache.kb() != defaultKB) {
			// First access to cache or default KB has changed (PersistencyLayer may have been
			// restarted).
			// Account names are matched case-insensitively (Ticket #29423): the cache is keyed by
			// the lower-cased name, while the stored name keeps its original spelling.
			byNameCache = new ItemByNameCache<>((DBKnowledgeBase) defaultKB, OBJECT_NAME, NAME_ATTRIBUTE,
				String.class, name -> name.toLowerCase(Locale.ROOT));
			BY_NAME_CACHE = byNameCache;
		}
		return byNameCache;
	}

	/**
	 * Return the instance of person for the given identifier.
	 * 
	 * @param kb
	 *        the knowledge base
	 * @param historyContext
	 *        The revision number in which the requested {@link Person} was known to be alive.
	 * @param id
	 *        The Knowledge Identifier of the person KO.
	 * 
	 * @return The requested {@link Person} in the given history context, or <code>null</code>, if
	 *         there was no such account at the requested point in time.
	 */
	public static Person byId(KnowledgeBase kb, long historyContext, TLID id) {
		if (historyContext != Revision.CURRENT_REV) {
			// Fall back: Find historic version of a deleted account.
			HistoryManager historyManager = HistoryUtils.getHistoryManager(kb);
			if (historyManager.hasHistory()) {
				Revision revision = historyManager.getRevision(historyContext);
				Person historicPerson =
					(Person) WrapperFactory.getWrapper(historyManager.getTrunk(), revision, id, OBJECT_NAME);
				if (historicPerson == null) {
					/* Note: Even a historic reference may not point to a valid person due to
					 * several reasons:
					 * 
					 * - The commit context id is not necessarily a person identifier (e.g. system
					 * context).
					 * 
					 * - The data might have been migrated from non-versioned storage and the person
					 * has been deleted before the time the repository was switched to versioned
					 * storage. */
					return null;
				}
	
				return historicPerson;
			}
		}
	
		return (Person) WrapperFactory.getWrapper(id, OBJECT_NAME, kb);
	}

	/**
	 * Null-safe check for the given {@link Person} to have administrative rights.
	 */
	public static boolean isAdmin(Person aUser) {
		if (aUser == null) {
			return false;
		}
	
		return aUser.isAdmin();
	}

}
