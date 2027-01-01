<?xml version="1.0" encoding="utf-8" ?>

<!--
	Replaces the computation through navigation steps of the attributes of the module "Contacts" by
	a storage class in the stored model (Ticket #31106).

	The "staff" of a company is the inverse reference of the company of a person and has no storage
	algorithm of its own.
-->
<xsl:stylesheet
	xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
	version="1.0"
>
	<xsl:import href="/WEB-INF/kbase/migration/tl-element/derived-storage.import.xslt"/>

	<xsl:template match="storage-algorithm"
		mode="replacement"
	>
		<xsl:param name="computation"/>
		<xsl:variable name="class">
			<xsl:choose>
				<xsl:when test="$computation='com.top_logic.contact.business.PersonContact#getFullname()'">
					<xsl:text>com.top_logic.contact.business.PersonContactFullNameStorage</xsl:text>
				</xsl:when>
			</xsl:choose>
		</xsl:variable>
		<xsl:choose>
			<xsl:when test="$computation='-Contacts:Contact.Person#company'">
				<!--
					The processors of the migration remove the script from "Contacts:Contact.Company#staff":
					Without a storage algorithm, an inverse reference has the same value.
				-->
				<storage-algorithm>
					<query expr="x -&gt; $x.referers(`Contacts:Contact.Person#company`)"/>
				</storage-algorithm>
			</xsl:when>
			<xsl:when test="$class != ''">
				<storage-algorithm>
					<implementation class="{$class}"/>
				</storage-algorithm>
			</xsl:when>
			<xsl:otherwise>
				<xsl:apply-imports/>
			</xsl:otherwise>
		</xsl:choose>
	</xsl:template>
</xsl:stylesheet>
