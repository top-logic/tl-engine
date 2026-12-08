/*
 * SPDX-FileCopyrightText: 2005 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.contact.business;

import java.util.Collection;

import com.top_logic.basic.StringServices;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.util.Country;
import com.top_logic.util.Utils;


/**
 * This class represents a company (thus a legal entity).
 * A {@link CompanyContact} may refer to a number of {@link PersonContact}s.
 * 
 * @author    <a href=mailto:jco@top-logic.com>jco</a>
 */
public class CompanyContact extends AbstractContact {
   
    /** 
     * Key identifying the line where company makes its money (Branche)
     *  
     * (it does not identify that company is a branch of some other company !) 
     */ 
    public static final String SECTOR_ATTRIBUTE = "sector"; 
    
	/** Type to use by default for {@link CompanyContact}s. */
    public static final String META_ELEMENT = "Contact.Company";

    /**
     * Reverse resolution of the company of a {@link PersonContact}.
     */
	public static final String ATTRIBUTE_STAFF = "staff";

	/**
	 * Name of the e-mail attribute.
	 */
	public static final String ATT_MAIL = "email";
	/**
	 * Name of the department attribute.
	 */
	public static final String ATT_DEPARTMENT = "department";
	/**
	 * Name of the sector attribute.
	 */
	public static final String ATT_SECTOR = "sector";
	/**
	 * Name of the attribute marking a supplier.
	 */
	public static final String ATT_SUPPLIER = "supplier";
	/**
	 * Name of the attribute marking a client.
	 */
	public static final String ATT_CLIENT = "client";

    /**
     * Creates a new {@link CompanyContact}.
     */
    public CompanyContact(KnowledgeObject ko) {
        super(ko);
    }

    /**
     * Sets the address values of this company.
     */
    public void setAddress (AddressHolder anAddress) {
        tUpdateByName (AddressHolder.STREET,anAddress.getProperty(AddressHolder.STREET));
        tUpdateByName (AddressHolder.ZIP_CODE,anAddress.getProperty(AddressHolder.ZIP_CODE));
        tUpdateByName (AddressHolder.CITY,anAddress.getProperty(AddressHolder.CITY));      
        tUpdateByName (AddressHolder.COUNTRY,anAddress.getCountry());
        tUpdateByName (AddressHolder.PHONE,anAddress.getProperty(AddressHolder.PHONE));
        tUpdateByName (AddressHolder.STATE,anAddress.getProperty(AddressHolder.STATE));
		tUpdateByName(AddressHolder.REMARKS, anAddress.getProperty(AddressHolder.REMARKS));
		tUpdateByName(AddressHolder.FKEY, anAddress.getProperty(AddressHolder.FKEY));
		tUpdateByName(AddressHolder.FKEY2, anAddress.getProperty(AddressHolder.FKEY2));
		tUpdateByName(AddressHolder.MAIL, anAddress.getProperty(AddressHolder.MAIL));
		tUpdateByName(AddressHolder.DEPARTMENT, anAddress.getProperty(AddressHolder.DEPARTMENT));
		tUpdateByName(AddressHolder.SECTOR, anAddress.getProperty(AddressHolder.SECTOR));
		boolean isSupplier = Utils.getbooleanValue(anAddress.getProperty(AddressHolder.SUPPLIER));
		tUpdateByName(AddressHolder.SUPPLIER, isSupplier);
		boolean isClient = Utils.getbooleanValue(anAddress.getProperty(AddressHolder.CLIENT));
		tUpdateByName(AddressHolder.CLIENT, isClient);
    }
    
    /**
     * The address values of this company.
     */
    public AddressHolder getAddress () {
        AddressHolder theAddress = new AddressHolder();
        theAddress.setProperty(AddressHolder.STREET,(String)this.tValueByName(AddressHolder.STREET));
        theAddress.setProperty(AddressHolder.ZIP_CODE,(String)this.tValueByName(AddressHolder.ZIP_CODE));
        theAddress.setProperty(AddressHolder.CITY,(String)this.tValueByName(AddressHolder.CITY));

        Country    theCountry = (Country)this.tValueByName(AddressHolder.COUNTRY);
        theAddress.setProperty(AddressHolder.COUNTRY,theCountry != null ? theCountry.getCode() : StringServices.EMPTY_STRING);
        theAddress.setProperty(AddressHolder.PHONE,(String)this.tValueByName(AddressHolder.PHONE));
        theAddress.setProperty(AddressHolder.STATE,(String)this.tValueByName(AddressHolder.STATE));
		theAddress.setProperty(AddressHolder.REMARKS, (String) this.tValueByName(AddressHolder.REMARKS));
		theAddress.setProperty(AddressHolder.FKEY, (String) this.tValueByName(AddressHolder.FKEY));
		theAddress.setProperty(AddressHolder.FKEY2, (String) this.tValueByName(AddressHolder.FKEY2));
		theAddress.setProperty(AddressHolder.MAIL, (String) this.tValueByName(AddressHolder.MAIL));
		theAddress.setProperty(AddressHolder.DEPARTMENT, (String) this.tValueByName(AddressHolder.DEPARTMENT));
		theAddress.setProperty(AddressHolder.SECTOR, (String) this.tValueByName(AddressHolder.SECTOR));
		Boolean isSupplier = (Boolean) this.tValueByName(AddressHolder.SUPPLIER);
		theAddress.setProperty(AddressHolder.SUPPLIER, Boolean.toString(isSupplier == null ? false : isSupplier));
		Boolean isClient = (Boolean) this.tValueByName(AddressHolder.CLIENT);
		theAddress.setProperty(AddressHolder.CLIENT, Boolean.toString(isClient == null ? false : isClient));
        return theAddress;
    }

    /**
     * Allow reading of the remarks.
     * 
     * @return null when value was null or Wrapper is invalid.
     */
    public String getSector() {
        return (String) this.tValueByName(SECTOR_ATTRIBUTE);
    }

	/**
	 * {@link PersonContact}s connected to this company contact via their <code>company</code>
	 * attribute.
	 */
	public Collection<PersonContact> getStaff() {
		return (Collection) this.tValueByName(ATTRIBUTE_STAFF);
	}

    /** 
     * Return the SAP number of the company contact.
     * 
     * @return    The SAP number of this company contact.
     * @see       #getForeignKey2()
     */
    public String getSAPNo() {
        return this.getForeignKey2();
    }
    
}
