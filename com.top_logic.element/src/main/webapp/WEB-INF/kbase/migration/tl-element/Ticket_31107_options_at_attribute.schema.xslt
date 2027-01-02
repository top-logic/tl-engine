<?xml version="1.0" encoding="utf-8" ?>

<!--
	Removes the computed attribute "constraint" from the stored table definition, whose class does not
	exist (Ticket #31107). The attribute has no column.
-->
<xsl:stylesheet
	xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
	version="1.0"
>
	<xsl:template match="mo_attribute[storage/value-factory/@class='com.top_logic.element.meta.kbbased.TLConstraintFactory']"/>

	<!-- standard copy template -->
	<xsl:template match="@* | node()">
		<xsl:copy>
			<xsl:apply-templates select="@* | node()"/>
		</xsl:copy>
	</xsl:template>
</xsl:stylesheet>
