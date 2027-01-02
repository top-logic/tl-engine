<?xml version="1.0" encoding="utf-8" ?>

<!--
	Replaces the options and filters that tl-contact defines by name by a TL-Script in the annotations
	of the stored model (Ticket #31107).

	The column contains neither the name nor the type of the changed attribute. Therefore, the script
	offers the objects of the type that the named options or the named filter produce.
-->
<xsl:stylesheet
	xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
	version="1.0"
>
	<xsl:import href="/WEB-INF/kbase/migration/tl-element/named-options.import.xslt"/>

	<xsl:template match="options"
		mode="function"
	>
		<xsl:param name="reference"/>
		<xsl:choose>
			<xsl:when test="$reference='PersonContact' or $reference='AnyPersonContact' or $reference='com.top_logic.contact.filter.CachedPersonContactGenerator'">
				<xsl:text>x -&gt; all(`Contacts:PersonContact`)</xsl:text>
			</xsl:when>
			<xsl:when test="$reference='Supplier' or $reference='com.top_logic.contact.filter.CachedSupplierGenerator'">
				<xsl:text>x -&gt; all(`Contacts:CompanyContact`).filter(company -&gt; $company.get(`Contacts:Contact.Company#supplier`))</xsl:text>
			</xsl:when>
			<xsl:when test="$reference='Client' or $reference='com.top_logic.contact.filter.CachedClientGenerator'">
				<xsl:text>x -&gt; all(`Contacts:CompanyContact`).filter(company -&gt; $company.get(`Contacts:Contact.Company#client`))</xsl:text>
			</xsl:when>
		</xsl:choose>
	</xsl:template>

	<xsl:template match="constraint"
		mode="function"
	>
		<xsl:param name="reference"/>
		<xsl:choose>
			<xsl:when test="$reference='PersonContact' or $reference='com.top_logic.contact.filter.PersonContactFilter'">
				<xsl:text>x -&gt; all(`Contacts:PersonContact`)</xsl:text>
			</xsl:when>
			<xsl:when test="$reference='CompanyContact' or $reference='com.top_logic.contact.filter.CompanyContactFilter'">
				<xsl:text>x -&gt; all(`Contacts:CompanyContact`)</xsl:text>
			</xsl:when>
			<xsl:when test="$reference='Supplier' or $reference='com.top_logic.contact.filter.SupplierFilter'">
				<xsl:text>x -&gt; all(`Contacts:CompanyContact`).filter(company -&gt; $company.get(`Contacts:Contact.Company#supplier`))</xsl:text>
			</xsl:when>
			<xsl:when test="$reference='Client' or $reference='com.top_logic.contact.filter.ClientFilter'">
				<xsl:text>x -&gt; all(`Contacts:CompanyContact`).filter(company -&gt; $company.get(`Contacts:Contact.Company#client`))</xsl:text>
			</xsl:when>
			<xsl:when test="$reference='com.top_logic.contact.filter.AlivePersonContactFilter'">
				<xsl:text>x -&gt; all(`Contacts:PersonContact`).filter(person -&gt; $person.get(`Contacts:PersonContact#account`) != null)</xsl:text>
			</xsl:when>
		</xsl:choose>
	</xsl:template>

	<xsl:template match="constraint"
		mode="condition"
	>
		<xsl:param name="reference"/>
		<xsl:choose>
			<xsl:when test="$reference='PersonContact' or $reference='com.top_logic.contact.filter.PersonContactFilter'">
				<xsl:text>$option.instanceOf(`Contacts:PersonContact`)</xsl:text>
			</xsl:when>
			<xsl:when test="$reference='CompanyContact' or $reference='com.top_logic.contact.filter.CompanyContactFilter'">
				<xsl:text>$option.instanceOf(`Contacts:CompanyContact`)</xsl:text>
			</xsl:when>
			<xsl:when test="$reference='Supplier' or $reference='com.top_logic.contact.filter.SupplierFilter'">
				<xsl:text>$option.instanceOf(`Contacts:CompanyContact`) &amp;&amp; $option.get(`Contacts:Contact.Company#supplier`)</xsl:text>
			</xsl:when>
			<xsl:when test="$reference='Client' or $reference='com.top_logic.contact.filter.ClientFilter'">
				<xsl:text>$option.instanceOf(`Contacts:CompanyContact`) &amp;&amp; $option.get(`Contacts:Contact.Company#client`)</xsl:text>
			</xsl:when>
			<xsl:when test="$reference='com.top_logic.contact.filter.AlivePersonContactFilter'">
				<xsl:text>$option.instanceOf(`Contacts:PersonContact`) &amp;&amp; $option.get(`Contacts:PersonContact#account`) != null</xsl:text>
			</xsl:when>
		</xsl:choose>
	</xsl:template>

	<!-- The number of an organizational unit is a default value, which needs no factory of its own. -->
	<xsl:template match="factory/@value[.='com.top_logic.contact.orgunit.DefaultOrgUnitFactory']">
		<xsl:attribute name="value">com.top_logic.contact.orgunit.OrgUnitFactory</xsl:attribute>
	</xsl:template>
</xsl:stylesheet>
