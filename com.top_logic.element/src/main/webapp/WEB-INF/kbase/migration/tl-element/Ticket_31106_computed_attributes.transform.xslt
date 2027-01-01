<?xml version="1.0" encoding="utf-8" ?>

<!--
	Replaces the computation through navigation steps of the attributes of the modules of tl-element
	by a storage class in the stored model (Ticket #31106).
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
				<xsl:when test="$computation='com.top_logic.dob.schema.config.DBColumnType#getDBType()'">
					<xsl:text>com.top_logic.element.model.storage.TLPrimitiveDBTypeStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.dob.schema.config.DBColumnType#getDBSize()'">
					<xsl:text>com.top_logic.element.model.storage.TLPrimitiveDBSizeStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.dob.schema.config.DBColumnType#getDBPrecision()'">
					<xsl:text>com.top_logic.element.model.storage.TLPrimitiveDBPrecisionStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.dob.schema.config.DBColumnType#isBinary()'">
					<xsl:text>com.top_logic.element.model.storage.TLPrimitiveBinaryStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.model.TLAssociation#getEnds()'">
					<xsl:text>com.top_logic.element.model.storage.TLAssociationEndsStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.model.DerivedTLTypePart#isDerived()'">
					<xsl:text>com.top_logic.element.model.storage.DerivedTLTypePartDerivedStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.model.TLStructuredTypePart#isOverride()'">
					<xsl:text>com.top_logic.element.model.storage.TLStructuredTypePartOverrideStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.model.TLStructuredTypePart#getDefinition()'">
					<xsl:text>com.top_logic.element.model.storage.TLStructuredTypePartDefinitionStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.model.TLAssociationEnd#getEndIndex()'">
					<xsl:text>com.top_logic.element.model.storage.TLAssociationEndIndexStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.model.TLReference#isBackwards()'">
					<xsl:text>com.top_logic.element.model.storage.TLReferenceBackwardsStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.model.TLReference#getOpposite()'">
					<xsl:text>com.top_logic.element.model.storage.TLReferenceOppositeStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.model.TLReference#getOppositeEnd()'">
					<xsl:text>com.top_logic.element.model.storage.TLReferenceOppositeEndStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.knowledge.wrap.list.FastListElement#isDefault()'">
					<xsl:text>com.top_logic.element.model.storage.TLClassifierDefaultStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.knowledge.service.Revision#getCommitNumber()'">
					<xsl:text>com.top_logic.element.model.storage.RevisionNumberStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.knowledge.service.Revision#resolveDate()'">
					<xsl:text>com.top_logic.element.model.storage.RevisionDateStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.knowledge.service.Revision#resolveAuthor()'">
					<xsl:text>com.top_logic.element.model.storage.RevisionAuthorStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.knowledge.service.Revision#getLog()'">
					<xsl:text>com.top_logic.element.model.storage.RevisionLogStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.knowledge.wrap.Document#getData()'">
					<xsl:text>com.top_logic.element.model.storage.DocumentContentStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.knowledge.wrap.WebFolder#getContent()'">
					<xsl:text>com.top_logic.element.model.storage.WebFolderContentStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.knowledge.wrap.person.Person#computeLocale()'">
					<xsl:text>com.top_logic.element.model.storage.PersonLocaleStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.element.changelog.model.ChangeSet#isRevert()'">
					<xsl:text>com.top_logic.element.model.storage.ChangeSetRevertStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.element.changelog.model.ChangeSet#isRedo()'">
					<xsl:text>com.top_logic.element.model.storage.ChangeSetRedoStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.element.version.TagWrapper#getRevisionDate()'">
					<xsl:text>com.top_logic.element.model.storage.TagDateStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.element.accesstoken.AccessTokenImpl#getName()'">
					<xsl:text>com.top_logic.element.model.storage.AccessTokenNameStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.element.accesstoken.AccessTokenImpl#getOwner()'">
					<xsl:text>com.top_logic.element.model.storage.AccessTokenOwnerStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.element.accesstoken.AccessTokenImpl#getCreatedAt()'">
					<xsl:text>com.top_logic.element.model.storage.AccessTokenCreatedStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.element.accesstoken.AccessTokenImpl#connectionKind()'">
					<xsl:text>com.top_logic.element.model.storage.AccessTokenKindStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.element.accesstoken.AccessTokenImpl#getPermissions()'">
					<xsl:text>com.top_logic.element.model.storage.AccessTokenPermissionsStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.tool.boundsec.wrap.Group#isDefaultGroup()'">
					<xsl:text>com.top_logic.element.model.storage.GroupDefaultStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='chain()'">
					<xsl:text>com.top_logic.element.model.storage.TLModelModelStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='owner'">
					<xsl:text>com.top_logic.element.model.storage.TLClassifierTypeStorage</xsl:text>
				</xsl:when>
			</xsl:choose>
		</xsl:variable>
		<xsl:variable name="reference">
			<xsl:choose>
				<xsl:when test="$computation='end/abstract' or $computation='end/aggregate' or $computation='end/bag' or $computation='end/composite' or $computation='end/deletionPolicy' or $computation='end/historyType' or $computation='end/mandatory' or $computation='end/multiple' or $computation='end/ordered' or $computation='end/type'">
					<xsl:text>end</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='module/model'">
					<xsl:text>module</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='owner/model'">
					<xsl:text>owner</xsl:text>
				</xsl:when>
			</xsl:choose>
		</xsl:variable>
		<xsl:choose>
			<xsl:when test="$reference != ''">
				<storage-algorithm>
					<implementation class="com.top_logic.element.model.storage.DelegatingValueStorage"
						attribute="{substring-after($computation, '/')}"
						reference="{$reference}"
					/>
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
