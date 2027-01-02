/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.contact.business;

import java.util.List;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.element.meta.TestWithModelExtension;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.CollectionUtil;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.meta.SimpleEditContext;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.form.model.utility.ListOptionModel;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

/**
 * Tests the options offered for the references to contacts.
 */
@SuppressWarnings("javadoc")
public class TestContactOptions extends TestWithModelExtension {

	private static final String MODULE = TestContactOptions.class.getName();

	private PersonContact _person;

	private CompanyContact _company;

	private TLObject _otherPerson;

	private TLObject _otherCompany;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		try (Transaction tx = beginTX()) {
			_person = ContactFactory.getInstance().createNewPersonContact("Person", "P");
			_company = ContactFactory.getInstance().createNewCompanyContact("Company", address());
			_otherPerson = create("OtherPerson");
			_otherCompany = create("OtherCompany");
			for (String attribute : List.of(AddressHolder.STREET, AddressHolder.ZIP_CODE, AddressHolder.CITY,
				AddressHolder.COUNTRY)) {
				_otherCompany.tUpdateByName(attribute, _company.tValueByName(attribute));
			}
			tx.commit();
		}
	}

	private static AddressHolder address() {
		AddressHolder address = new AddressHolder();
		address.setProperty(AddressHolder.STREET, "Street 1");
		address.setProperty(AddressHolder.ZIP_CODE, "12345");
		address.setProperty(AddressHolder.CITY, "City");
		address.setProperty(AddressHolder.COUNTRY, "DE");
		return address;
	}

	private static TLObject create(String typeName) {
		TLClass type = (TLClass) TLModelUtil.findType(MODULE + ":" + typeName);
		TLObject result = ModelService.getInstance().getFactory().createObject(type);
		result.tUpdateByName(AbstractContact.NAME_ATTRIBUTE, typeName);
		return result;
	}

	@Override
	protected void tearDown() throws Exception {
		delete(_person, _company, _otherPerson, _otherCompany);
		super.tearDown();
	}

	/** Only a {@link CompanyContact} can be the company of a person, no other kind of company. */
	public void testCompany() {
		assertTrue("The other company conforms to the type of the reference.",
			TLModelUtil.isCompatibleInstance(part("Contacts:Contact.Person#company").getType(), _otherCompany));

		assertEquals(Set.of(_company), options("Contacts:Contact.Person#company"));
	}

	/** Only a {@link PersonContact} can be the head of an organizational unit. */
	public void testBoss() {
		assertEquals(Set.of(_person), options("orgStructure:OrgUnit.base#boss"));
	}

	/** Only a {@link PersonContact} can be a member of an organizational unit. */
	public void testMember() {
		assertEquals(Set.of(_person), options("orgStructure:OrgUnit.base#member"));
	}

	private static Set<?> options(String attribute) {
		ListOptionModel<?> options =
			(ListOptionModel<?>) AttributeOperations.allOptions(SimpleEditContext.createContext(part(attribute)));
		return CollectionUtil.toSet(options.getBaseModel());
	}

	private static TLStructuredTypePart part(String attribute) {
		return (TLStructuredTypePart) TLModelUtil.resolveQualifiedName(attribute);
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(new ModelExtensionTestSetup(TestContactOptions.class));
	}

}
