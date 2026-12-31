<?xml version="1.0" encoding="utf-8" ?>

<xsl:stylesheet xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
	version="1.0"
>
	<!-- standard copy template -->
	<xsl:template match="node()|@*">
		<xsl:copy>
			<xsl:apply-templates select="node()|@*"/>
		</xsl:copy>
	</xsl:template>

	<!-- Remove the tables of the journal of changes. -->
	<xsl:template match="additional-tables/tables/table[
		@name = 'JOURNAL_LINE_STORAGE'
		or @name = 'JOURNAL_ENTRY_STORAGE'
		or @name = 'JOURNAL_ATTRIBUTE_PRE'
		or @name = 'JOURNAL_ATTRIBUTE_POST'
		or @name = 'JOURNAL_ATTRIBUTE_MESSAGE']"/>
</xsl:stylesheet>
