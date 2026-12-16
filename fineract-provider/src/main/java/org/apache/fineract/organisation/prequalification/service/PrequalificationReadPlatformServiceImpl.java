/**
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership. The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.apache.fineract.organisation.prequalification.service;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.ObjectUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.fineract.infrastructure.codes.data.CodeValueData;
import org.apache.fineract.infrastructure.codes.service.CodeValueReadPlatformService;
import org.apache.fineract.infrastructure.core.data.ApiParameterError;
import org.apache.fineract.infrastructure.core.data.EnumOptionData;
import org.apache.fineract.infrastructure.core.domain.JdbcSupport;
import org.apache.fineract.infrastructure.core.exception.PlatformApiDataValidationException;
import org.apache.fineract.infrastructure.core.service.Page;
import org.apache.fineract.infrastructure.core.service.PaginationHelper;
import org.apache.fineract.infrastructure.core.service.SearchParameters;
import org.apache.fineract.infrastructure.core.service.database.DatabaseSpecificSQLGenerator;
import org.apache.fineract.infrastructure.dataqueries.service.GenericDataService;
import org.apache.fineract.infrastructure.security.service.PlatformSecurityContext;
import org.apache.fineract.infrastructure.security.utils.ColumnValidator;
import org.apache.fineract.organisation.committee.data.CommitteeApprovalsData;
import org.apache.fineract.organisation.committee.mappers.RequiredCommitteeApprovalsMapper;
import org.apache.fineract.organisation.prequalification.data.BuroData;
import org.apache.fineract.organisation.prequalification.data.GroupPrequalificationData;
import org.apache.fineract.organisation.prequalification.data.LoanData;
import org.apache.fineract.organisation.prequalification.data.MemberPrequalificationData;
import org.apache.fineract.organisation.prequalification.data.PrequalificationChecklistData;
import org.apache.fineract.organisation.prequalification.data.RenegotiationData;
import org.apache.fineract.organisation.prequalification.domain.BuroCheckClassification;
import org.apache.fineract.organisation.prequalification.domain.PreQualificationGroupRepository;
import org.apache.fineract.organisation.prequalification.domain.PreQualificationStatusLogRepository;
import org.apache.fineract.organisation.prequalification.domain.PreQualificationsEnumerations;
import org.apache.fineract.organisation.prequalification.domain.PreQualificationsMemberEnumerations;
import org.apache.fineract.organisation.prequalification.domain.PrequalificationGroup;
import org.apache.fineract.organisation.prequalification.domain.PrequalificationMemberIndication;
import org.apache.fineract.organisation.prequalification.domain.PrequalificationStatus;
import org.apache.fineract.organisation.prequalification.domain.PrequalificationStatusLog;
import org.apache.fineract.organisation.prequalification.domain.PrequalificationTimeline;
import org.apache.fineract.organisation.prequalification.domain.PrequalificationType;
import org.apache.fineract.organisation.prequalification.domain.Renegotiation;
import org.apache.fineract.organisation.prequalification.domain.RenegotiationRepositoryWrapper;
import org.apache.fineract.organisation.prequalification.domain.SubStatusEnumerations;
import org.apache.fineract.portfolio.client.service.ClientChargeWritePlatformServiceJpaRepositoryImpl;
import org.apache.fineract.portfolio.collateral.domain.LoanCollateralRepository;
import org.apache.fineract.portfolio.loanaccount.domain.LoanRepositoryWrapper;
import org.apache.fineract.portfolio.loanaccount.service.LoanReadPlatformService;
import org.apache.fineract.useradministration.domain.AppUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;

@Service
@Slf4j
@RequiredArgsConstructor
public class PrequalificationReadPlatformServiceImpl implements PrequalificationReadPlatformService {

    private static final Logger LOG = LoggerFactory.getLogger(ClientChargeWritePlatformServiceJpaRepositoryImpl.class);
    private final PreQualificationStatusLogRepository preQualificationLogRepository;
    private final PlatformSecurityContext context;
    private final CodeValueReadPlatformService codeValueReadPlatformService;
    private final JdbcTemplate jdbcTemplate;
    private final PaginationHelper paginationHelper;
    private final ColumnValidator columnValidator;
    private final PrequalificationsGroupMapper prequalificationsGroupMapper = new PrequalificationsGroupMapper();
    private final PrequalificationsGroupMappingsMapper mappingsMapper = new PrequalificationsGroupMappingsMapper();
    private final PrequalificationIndividualMappingsMapper prequalificationIndividualMappingsMapper = new PrequalificationIndividualMappingsMapper();
    private final PrequalificationsMemberMapper prequalificationsMemberMapper = new PrequalificationsMemberMapper();
    private final RequiredCommitteeApprovalsMapper committeeApprovalsMapper = new RequiredCommitteeApprovalsMapper();
    private final DatabaseSpecificSQLGenerator sqlGenerator;
    private final GenericDataService genericDataService;
    private final PrequalificationChecklistReadPlatformService prequalificationChecklistReadPlatformService;
    private final LoanRepositoryWrapper loanRepositoryWrapper;
    private final LoanReadPlatformService loanReadPlatformService;
    private final LoanCollateralRepository collateralRepository;
    private final PreQualificationGroupRepository preQualificationGroupRepository;
    private final RenegotiationRepositoryWrapper renegotiationsRepositorWrapper;

    @Override
    public Page<GroupPrequalificationData> retrieveAll(SearchParameters searchParameters) {

        if (searchParameters != null && searchParameters.getStatus() != null
                && PrequalificationStatus.fromString(searchParameters.getStatus()) == PrequalificationStatus.INVALID) {
            final List<ApiParameterError> dataValidationErrors = new ArrayList<>();
            final String defaultUserMessage = "The status value '" + searchParameters.getStatus() + "' is not supported.";
            final ApiParameterError error = ApiParameterError.parameterError("validation.msg.client.status.value.is.not.supported",
                    defaultUserMessage, "status", searchParameters.getStatus());
            dataValidationErrors.add(error);
            throw new PlatformApiDataValidationException(dataValidationErrors);
        }

        final boolean groupListing = isGroupListing(searchParameters);
        final List<Object> filterParams = new ArrayList<>();
        final String extraCriteria = searchParameters != null ? buildSqlStringFromBlacklistCriteria(searchParameters, filterParams, true)
                : "";

        final StringBuilder whereClause = new StringBuilder(" where g.prequalification_number is not null ");
        if (StringUtils.isNotBlank(extraCriteria)) {
            whereClause.append(" and (").append(extraCriteria).append(")");
        }

        final String filterFrom = this.prequalificationsGroupMapper.listFilterFrom();

        final String countSql = "select count(distinct g.id) " + filterFrom + whereClause;
        final Integer totalFilteredRecords = ObjectUtils
                .defaultIfNull(this.jdbcTemplate.queryForObject(countSql, Integer.class, filterParams.toArray()), 0);

        final StringBuilder idSql = new StringBuilder("select distinct g.id ").append(filterFrom).append(whereClause);
        appendListOrderBy(idSql, searchParameters);
        if (searchParameters != null && searchParameters.isLimited()) {
            idSql.append(' ');
            if (searchParameters.isOffset()) {
                idSql.append(sqlGenerator.limit(searchParameters.getLimit(), searchParameters.getOffset()));
            } else {
                idSql.append(sqlGenerator.limit(searchParameters.getLimit()));
            }
        }

        final List<Long> prequalificationIds = this.jdbcTemplate.queryForList(idSql.toString(), Long.class, filterParams.toArray());
        if (prequalificationIds.isEmpty()) {
            return new Page<>(Collections.emptyList(), totalFilteredRecords);
        }

        final List<Object> enrichParams = new ArrayList<>(prequalificationIds);
        final String inClause = prequalificationIds.stream().map(id -> "?").collect(Collectors.joining(", "));
        final String enrichSql = "select "
                + (groupListing ? this.prequalificationsGroupMapper.gpSchema() : this.prequalificationsGroupMapper.schema())
                + " where g.id in (" + inClause + ")" + buildEnrichOrderBy(prequalificationIds);

        final List<GroupPrequalificationData> pageItems = this.jdbcTemplate.query(enrichSql, this.prequalificationsGroupMapper,
                enrichParams.toArray());
        return new Page<>(pageItems, totalFilteredRecords);
    }

    private boolean isGroupListing(final SearchParameters searchParameters) {
        return searchParameters != null && (StringUtils.equals(searchParameters.getGroupingType(), "group")
                || StringUtils.equals(searchParameters.getType(), "checked"));
    }

    private void appendListOrderBy(final StringBuilder sqlBuilder, final SearchParameters searchParameters) {
        if (searchParameters != null && searchParameters.isOrderByRequested()) {
            sqlBuilder.append(" order by ").append(searchParameters.getOrderBy());
            this.columnValidator.validateSqlInjection(sqlBuilder.toString(), searchParameters.getOrderBy());
            if (searchParameters.isSortOrderProvided()) {
                sqlBuilder.append(' ').append(searchParameters.getSortOrder());
                this.columnValidator.validateSqlInjection(sqlBuilder.toString(), searchParameters.getSortOrder());
            }
        } else {
            sqlBuilder.append(" order by g.id desc ");
        }
    }

    private String buildEnrichOrderBy(final List<Long> prequalificationIds) {
        if (prequalificationIds.isEmpty()) {
            return " order by g.id desc ";
        }
        return " order by field(g.id, " + prequalificationIds.stream().map(String::valueOf).collect(Collectors.joining(", ")) + ") ";
    }

    @Override
    public GroupPrequalificationData retrieveOne(Long groupId) {

        final String sql = "select " + this.prequalificationsGroupMapper.schema() + " WHERE g.id = ? ";
        final GroupPrequalificationData clientData = this.jdbcTemplate.queryForObject(sql, this.prequalificationsGroupMapper,
                new Object[] { groupId });

        if (clientData != null) {
            final String membersql = "select " + this.prequalificationsMemberMapper.detailSchema() + " WHERE m.group_id = ? ";
            List<MemberPrequalificationData> members = this.jdbcTemplate.query(membersql, this.prequalificationsMemberMapper,
                    new Object[] { groupId, groupId, groupId, groupId, groupId });

            final Map<Long, LoanData> loanDataByLoanId = loadLoanEnrichmentData(members);
            for (MemberPrequalificationData memberPrequalificationData : members) {
                Integer status = PrequalificationMemberIndication.NONE.getValue();
                if (memberPrequalificationData.getActiveBlacklistCount() > 0) {
                    status = PrequalificationMemberIndication.ACTIVE.getValue();
                } else if (memberPrequalificationData.getInActiveBlacklistCount() > 0) {
                    status = PrequalificationMemberIndication.INACTIVE.getValue();
                }
                if (memberPrequalificationData.getActiveBlacklistCount() <= 0
                        && memberPrequalificationData.getInActiveBlacklistCount() <= 0) {
                    status = PrequalificationMemberIndication.NONE.getValue();
                }
                final EnumOptionData enumOptionData = PreQualificationsMemberEnumerations.status(status);
                memberPrequalificationData.setStatus(enumOptionData);
                memberPrequalificationData.setStatus(PreQualificationsMemberEnumerations.status(status));

                final LoanData loanData = loanDataByLoanId.getOrDefault(memberPrequalificationData.getLoanId(),
                        new LoanData(null, null, null, null, null));
                memberPrequalificationData.setCollateral(loanData.getCollateral());
                memberPrequalificationData.setDestination(loanData.getDestination());
                memberPrequalificationData.setInterestRatePerPeriod(loanData.getInterestRatePerPeriod());
                memberPrequalificationData.setPeriod(loanData.getPeriod());
                memberPrequalificationData.setQuotaAmount(loanData.getQuotaAmount());
            }
            clientData.updateMembers(members);

            Optional<PrequalificationGroup> group = preQualificationGroupRepository.findById(groupId);
            clientData.setExceptionComment(group.isPresent() ? group.get().getExceptionComments() : "");
            clientData.setComments(group.isPresent() ? group.get().getComments() : "");
            clientData.setLatestComments(group.isPresent() ? group.get().getComments() : "");

            List<PrequalificationStatusLog> prequalificationStatusLogs = this.preQualificationLogRepository.groupStatusLogs(groupId);
            List<PrequalificationTimeline> currentStatusTimeline = resolveCurrentStatusTimeline(group.get(), prequalificationStatusLogs);
            List<EnumOptionData> expectedTimeline = resolveFutureStatusTimeline();
            if (group.get().getLoanProduct().getRequireCommitteeApproval() != null
                    && group.get().getLoanProduct().getRequireCommitteeApproval()) {
                expectedTimeline = resolveCommitteeApprovalsTimeline(clientData, group.get(), expectedTimeline);
            }
            clientData.updateCurrentStatusTimeline(currentStatusTimeline);
            clientData.updateExpectedStatusTimeline(expectedTimeline);

            List<Renegotiation> renegotiations = this.renegotiationsRepositorWrapper.getRenegotiationByPrequalificationId(groupId);
            // map entities to DTOs
            List<RenegotiationData> renegotiationData = renegotiations.stream().map(RenegotiationData::of).toList();
            clientData.updateRenegotiations(renegotiationData);
        }

        return clientData;
    }

    private List<EnumOptionData> resolveCommitteeApprovalsTimeline(GroupPrequalificationData clientData,
            PrequalificationGroup prequalificationGroup, List<EnumOptionData> expectedTimeline) {
        BigDecimal totalApprovedAmount = clientData.getTotalApprovedAmount();
        if (prequalificationGroup.getStatus() >= PrequalificationStatus.HARD_POLICY_CHECKED.getValue()
                && !prequalificationGroup.getStatus().equals(PrequalificationStatus.TIME_EXPIRED.getValue())) {
            PrequalificationChecklistData prequalificationChecklistData = this.prequalificationChecklistReadPlatformService
                    .retrieveHardPolicyValidationResults(prequalificationGroup.getId());
            List<List<String>> rows = prequalificationChecklistData.getMembers().getRows();
            AtomicReference<Integer> redCountRef = new AtomicReference<>(0);
            for (List<String> innerList : rows) {
                innerList.forEach(item -> {
                    if ("RED".equalsIgnoreCase(item) || "ORANGE".equalsIgnoreCase(item) || "YELLOW".equalsIgnoreCase(item)) {
                        redCountRef.getAndSet(redCountRef.get() + 1);
                    }
                });
            }
            Integer errorWarningsCount = redCountRef.get();
            final String membersql = "select " + this.committeeApprovalsMapper.schema() + " "
                    + "WHERE ? BETWEEN c.from_amount AND c.to_amount " + "AND ( " + "    (? > c.limit AND c.condition = 'GREATER_THAN') "
                    + "    OR (? <= c.limit AND c.condition = 'LESS_THAN') ) ORDER BY cv.code_value desc;";

            List<CommitteeApprovalsData> members = this.jdbcTemplate.query(membersql, this.committeeApprovalsMapper,
                    new Object[] { totalApprovedAmount, errorWarningsCount, errorWarningsCount });
            if (!members.isEmpty()) {
                members.forEach(committeeApprovalsData -> {
                    expectedTimeline.add(committeeApprovalsData.getApprovalData());
                });
            }
        }
        return expectedTimeline;
    }

    private List<EnumOptionData> resolveFutureStatusTimeline() {
        List<EnumOptionData> statusTimeline = new ArrayList<>();
        statusTimeline.add(PreQualificationsEnumerations.status(PrequalificationStatus.PENDING));
        statusTimeline.add(PreQualificationsEnumerations.status(PrequalificationStatus.BLACKLIST_CHECKED));
        statusTimeline.add(PreQualificationsEnumerations.status(PrequalificationStatus.CONSENT_ADDED));
        statusTimeline.add(PreQualificationsEnumerations.status(PrequalificationStatus.BURO_CHECKED));
        statusTimeline.add(PreQualificationsEnumerations.status(PrequalificationStatus.HARD_POLICY_CHECKED));
        statusTimeline.add(PreQualificationsEnumerations.status(PrequalificationStatus.AGENCY_LEAD_PENDING_APPROVAL));
        statusTimeline.add(PreQualificationsEnumerations.status(PrequalificationStatus.ANALYSIS_UNIT_PENDING_APPROVAL));
        return statusTimeline;
    }

    private List<PrequalificationTimeline> resolveCurrentStatusTimeline(PrequalificationGroup prequalificationGroup,
            List<PrequalificationStatusLog> statusLogList) {
        List<PrequalificationTimeline> statusTimeline = new ArrayList<>();
        long index = 1L;
        statusTimeline.add(new PrequalificationTimeline(PreQualificationsEnumerations.status(PrequalificationStatus.PENDING),
                prequalificationGroup.getAddedBy().getDisplayName(), prequalificationGroup.getCreatedAt().toString(),
                "Prequalification created", index));
        index++;
        Collections.sort(statusLogList);
        for (PrequalificationStatusLog status : statusLogList) {
            EnumOptionData statusData = PreQualificationsEnumerations.status(status.getToStatus());
            PrequalificationTimeline prequalificationTimeline = new PrequalificationTimeline(statusData,
                    status.getAddedBy().getDisplayName(), status.getDateCreated().toString(), status.getComments(), index);
            statusTimeline.add(prequalificationTimeline);
            index++;
        }
        return statusTimeline;
    }

    @Override
    public Long retrieveAgencyId(Long prequalificationId) {
        final List<Long> agencyIds = this.jdbcTemplate.queryForList("SELECT agency_id FROM m_prequalification_group WHERE id = ?",
                Long.class, prequalificationId);
        return agencyIds.isEmpty() ? null : agencyIds.get(0);
    }

    private Map<Long, LoanData> loadLoanEnrichmentData(final List<MemberPrequalificationData> members) {
        final List<Long> loanIds = members.stream().map(MemberPrequalificationData::getLoanId).filter(Objects::nonNull).distinct().toList();
        if (loanIds.isEmpty()) {
            return new HashMap<>();
        }
        final String inClause = loanIds.stream().map(id -> "?").collect(Collectors.joining(", "));
        final String loanSql = """
                SELECT
                    ml.id AS loanId,
                    ml.nominal_interest_rate_per_period AS interestRatePerPeriod,
                    ml.term_frequency AS period,
                    purpose.code_value AS destination,
                    (
                        SELECT COALESCE(rs.principal_amount, 0)
                            - COALESCE(rs.principal_completed_derived, 0)
                            - COALESCE(rs.principal_writtenoff_derived, 0)
                            + COALESCE(rs.interest_amount, 0)
                            - COALESCE(rs.interest_completed_derived, 0)
                            - COALESCE(rs.interest_waived_derived, 0)
                            - COALESCE(rs.interest_writtenoff_derived, 0)
                            + COALESCE(rs.fee_charges_amount, 0)
                            - COALESCE(rs.fee_charges_completed_derived, 0)
                            - COALESCE(rs.fee_charges_writtenoff_derived, 0)
                            - COALESCE(rs.fee_charges_waived_derived, 0)
                            + COALESCE(rs.penalty_charges_amount, 0)
                            - COALESCE(rs.penalty_charges_completed_derived, 0)
                            - COALESCE(rs.penalty_charges_writtenoff_derived, 0)
                            - COALESCE(rs.penalty_charges_waived_derived, 0)
                        FROM m_loan_repayment_schedule rs
                        WHERE rs.loan_id = ml.id AND rs.installment = 1
                        LIMIT 1
                    ) AS quotaAmount,
                    (
                        SELECT cv.code_value
                        FROM m_loan_collateral lc
                        INNER JOIN m_code_value cv ON cv.id = lc.type_cv_id
                        WHERE lc.loan_id = ml.id
                        ORDER BY lc.id
                        LIMIT 1
                    ) AS collateral
                FROM m_loan ml
                LEFT JOIN m_code_value purpose ON purpose.id = ml.loanpurpose_cv_id
                WHERE ml.id IN (%s)
                """.formatted(inClause);

        final Map<Long, LoanData> loanDataById = new HashMap<>();
        this.jdbcTemplate.query(loanSql, rs -> {
            final Long loanId = JdbcSupport.getLong(rs, "loanId");
            loanDataById.put(loanId,
                    new LoanData(JdbcSupport.getBigDecimalDefaultToZeroIfNull(rs, "quotaAmount"),
                            JdbcSupport.getBigDecimalDefaultToNullIfZero(rs, "interestRatePerPeriod"), JdbcSupport.getInteger(rs, "period"),
                            rs.getString("collateral"), rs.getString("destination")));
        }, loanIds.toArray());
        return loanDataById;
    }

    @Override
    public GroupPrequalificationData prequalifyExistingGroup(Long groupId) {
        return null;
    }

    @Override
    public Page<MemberPrequalificationData> retrieveAllMembers(SearchParameters searchParameters) {
        if (searchParameters != null && searchParameters.getStatus() != null
                && PrequalificationStatus.fromString(searchParameters.getStatus()) == PrequalificationStatus.INVALID) {
            final List<ApiParameterError> dataValidationErrors = new ArrayList<>();
            final String defaultUserMessage = "The status value '" + searchParameters.getStatus() + "' is not supported.";
            final ApiParameterError error = ApiParameterError.parameterError("validation.msg.client.status.value.is.not.supported",
                    defaultUserMessage, "status", searchParameters.getStatus());
            dataValidationErrors.add(error);
            throw new PlatformApiDataValidationException(dataValidationErrors);
        }
        List<Object> paramList = new ArrayList<>();
        final StringBuilder sqlBuilder = new StringBuilder(200);
        sqlBuilder.append("select " + sqlGenerator.calcFoundRows() + " ");
        sqlBuilder.append(this.prequalificationsMemberMapper.schema());
        sqlBuilder.append(" where m.group_id is null ");

        if (searchParameters != null) {

            final String extraCriteria = buildSqlStringFromBlacklistCriteria(searchParameters, paramList, false);

            if (StringUtils.isNotBlank(extraCriteria)) {
                sqlBuilder.append(" and (").append(extraCriteria).append(")");
            }

            if (searchParameters.isOrderByRequested()) {
                sqlBuilder.append(" order by ").append(searchParameters.getOrderBy());
                this.columnValidator.validateSqlInjection(sqlBuilder.toString(), searchParameters.getOrderBy());
                if (searchParameters.isSortOrderProvided()) {
                    sqlBuilder.append(' ').append(searchParameters.getSortOrder());
                    this.columnValidator.validateSqlInjection(sqlBuilder.toString(), searchParameters.getSortOrder());
                }
            } else {
                sqlBuilder.append(" order by m.id desc ");
            }

            if (searchParameters.isLimited()) {
                sqlBuilder.append(" ");
                if (searchParameters.isOffset()) {
                    sqlBuilder.append(sqlGenerator.limit(searchParameters.getLimit(), searchParameters.getOffset()));
                } else {
                    sqlBuilder.append(sqlGenerator.limit(searchParameters.getLimit()));
                }
            }
        }
        return this.paginationHelper.fetchPage(this.jdbcTemplate, sqlBuilder.toString(), paramList.toArray(),
                this.prequalificationsMemberMapper);
    }

    @Override
    public MemberPrequalificationData retrieveOneMember(Long clientId) {
        final String sql = "select " + this.prequalificationsMemberMapper.schema() + " where m.id = ? ";
        final MemberPrequalificationData clientData = this.jdbcTemplate.queryForObject(sql, this.prequalificationsMemberMapper,
                new Object[] { clientId });
        return clientData;
    }

    @Override
    public Collection<GroupPrequalificationData> retrievePrequalificationGroupsMappings(Long groupId) {
        final String sql = "select " + this.mappingsMapper.schema() + " where GR.group_id = ? ";
        Collection<GroupPrequalificationData> prequalificationGroups = this.jdbcTemplate.query(sql, this.mappingsMapper,
                new Object[] { groupId });
        return prequalificationGroups;
    }

    @Override
    public Collection<GroupPrequalificationData> retrieveGroupByPrequalificationId(Long prequalificationId) {
        final String sql = "select " + this.mappingsMapper.schema() + " where PG.id = ? ";
        Collection<GroupPrequalificationData> prequalificationGroups = this.jdbcTemplate.query(sql, this.mappingsMapper,
                new Object[] { prequalificationId });
        return prequalificationGroups;
    }

    @Override
    public Collection<GroupPrequalificationData> retrievePrequalificationIndividualMappings(final Long clientId) {
        final String sql = "select " + this.prequalificationIndividualMappingsMapper.schema() + " WHERE mc.id = ? AND mpg.status = 600";
        final Collection<GroupPrequalificationData> prequalificationGroups = this.jdbcTemplate.query(sql,
                this.prequalificationIndividualMappingsMapper, new Object[] { clientId });
        return prequalificationGroups;
    }

    @Override
    public List<String> retrieveHistoryComments(Long groupId, boolean type) {
        return this.preQualificationLogRepository.findComments(groupId, type);
    }

    private String buildSqlStringFromBlacklistCriteria(final SearchParameters searchParameters, List<Object> paramList, boolean isGroup) {

        AppUser appUser = this.context.authenticatedUser();
        // E1-15: un usuario puede pertenecer a varios comités; la bandeja muestra los casos de todos ellos (antes solo el de id menor)
        String committeeQuery = "select committee_id from m_committee_user where user_id = ? order by committee_id asc";
        final List<Long> committeeIdList = this.jdbcTemplate.queryForList(committeeQuery, Long.class, appUser.getId());

        final List<CodeValueData> committeeValues = new ArrayList<>();
        for (final Long committeeId : committeeIdList) {
            committeeValues.add(this.codeValueReadPlatformService.retrieveCodeValue(committeeId));
        }
        String sqlSearch = searchParameters.getSqlSearch();
        final Long officeId = searchParameters.getOfficeId();
        final Long centerId = searchParameters.getCenterId();
        final Long agencyId = searchParameters.getAgencyId();
        final String dpiNumber = searchParameters.getName();
        final String status = searchParameters.getStatus();
        final String type = searchParameters.getType();
        final String groupName = searchParameters.getGroupName();
        final String centerName = searchParameters.getCenterName();
        final String groupingType = searchParameters.getGroupingType();

        String extraCriteria = "";

        if (StringUtils.equals(groupingType, "group") || StringUtils.equals(type, "checked")) {
            extraCriteria += " and g.prequalification_type_enum = ? ";
            paramList.add(PrequalificationType.GROUP.getValue());
        }

        extraCriteria += " and (moind.hierarchy LIKE CONCAT(?, '%') OR ? like CONCAT(moind.hierarchy, '%'))";
        paramList.add(appUser.getOffice().getHierarchy());
        paramList.add(appUser.getOffice().getHierarchy());

        if (StringUtils.equals(groupingType, "individual")) {
            extraCriteria += " and g.prequalification_type_enum = ? ";
            paramList.add(PrequalificationType.INDIVIDUAL.getValue());
            if (dpiNumber != null) {
                extraCriteria += " and g.dpi = ? ";
                paramList.add(dpiNumber);
            }
        }
        if (StringUtils.equals(groupingType, "pae")) {
            extraCriteria += " and g.prequalification_type_enum = ? ";
            paramList.add(PrequalificationType.PAE.getValue());
            if (dpiNumber != null) {
                extraCriteria += " and g.dpi = ? ";
                paramList.add(dpiNumber);
            }
        }

        if (agencyId != null) {
            extraCriteria += " and g.agency_id = ? ";
            paramList.add(agencyId);
        }

        if (sqlSearch != null && !isGroup) {
            extraCriteria += " and (m.name like '%" + sqlSearch + "%' OR m.dpi='" + sqlSearch + "') ";
        }

        if (sqlSearch != null && isGroup) {
            extraCriteria += " and (g.group_name like '%" + sqlSearch + "%' OR pc.display_name='%" + sqlSearch + "%') ";
        }

        if (officeId != null) {
            extraCriteria += " and c.office_id = ? ";
            paramList.add(officeId);
        }

        if (centerId != null) {
            extraCriteria += " and g.center_id = ? ";
            paramList.add(centerId);
        }

        if (dpiNumber != null) {
            paramList.add(dpiNumber);
            extraCriteria += " and g.prequalification_number like concat('%', ?, '%') ";
        }

        if (groupName != null) {
            paramList.add(groupName);
            extraCriteria += " and g.group_name like concat('%', ?, '%') ";
        }

        if (centerName != null) {
            paramList.add(centerName);
            extraCriteria += " and pc.display_name like concat('%', ?, '%') ";
        }

        if (status != null) {
            PrequalificationStatus prequalificationStatus = PrequalificationStatus.fromString(status);
            extraCriteria += " and g.status = " + prequalificationStatus.getValue() + " ";
        } else {
            extraCriteria += " and g.status NOT IN (" + PrequalificationStatus.REJECTED.getValue().toString() + ") ";
        }

        if (type != null) {
            if (type.equals("existing")) {
                extraCriteria += " and g.group_id is not null ";
            } else if (type.equals("checked")) {
                extraCriteria += " and g.status = " + PrequalificationStatus.BURO_CHECKED.getValue().toString() + " "
                        + "and not exists (select 1 from m_group mg_checked where mg_checked.prequalification_id = g.id) ";
            } else if (type.equals("analysis")) {
                extraCriteria += " and g.status IN( " + PrequalificationStatus.ANALYSIS_UNIT_PENDING_APPROVAL.getValue().toString() + ", "
                        + PrequalificationStatus.ANALYSIS_UNIT_PENDING_APPROVAL_WITH_EXCEPTIONS.getValue().toString() + ") ";
            } else if (type.equals("agency")) {
                extraCriteria += " and g.status IN( " + PrequalificationStatus.AGENCY_LEAD_PENDING_APPROVAL.getValue().toString() + ", "
                        + PrequalificationStatus.AGENCY_LEAD_PENDING_APPROVAL_WITH_EXCEPTIONS.getValue().toString() + ") ";
            } else if (type.equals("exceptionsqueue")) {
                extraCriteria += " and g.status IN( " + PrequalificationStatus.AGENCY_LEAD_APPROVED_WITH_EXCEPTIONS.getValue().toString()
                        + ") ";
            } else if (type.equals("committeeapprovals")) {

                if (committeeValues.isEmpty()) {
                    extraCriteria += " and g.status IN( " + PrequalificationStatus.PRE_COMMITTEE_D_PENDING_APPROVAL.getValue().toString()
                            + ", " + PrequalificationStatus.PRE_COMMITTEE_C_PENDING_APPROVAL.getValue().toString() + ", "
                            + PrequalificationStatus.PRE_COMMITTEE_B_PENDING_APPROVAL.getValue().toString() + ", "
                            + PrequalificationStatus.PRE_COMMITTEE_D_PENDING_APPROVAL_WITH_EXCEPTIONS.getValue().toString() + ", "
                            + PrequalificationStatus.PRE_COMMITTEE_C_PENDING_APPROVAL_WITH_EXCEPTIONS.getValue().toString() + ", "
                            + PrequalificationStatus.PRE_COMMITTEE_B_PENDING_APPROVAL_WITH_EXCEPTIONS.getValue().toString() + ", "
                            + PrequalificationStatus.PRE_COMMITTEE_A_PENDING_APPROVAL_WITH_EXCEPTIONS.getValue().toString() + ", "
                            + PrequalificationStatus.PRE_COMMITTEE_A_PENDING_APPROVAL.getValue().toString() + ") ";
                } else {
                    final Set<String> committeeStatuses = new LinkedHashSet<>();
                    for (final CodeValueData committeeValue : committeeValues) {
                        committeeStatuses.addAll(Arrays.asList(resolveCommitteeGroupStatus(committeeValue).split(",\\s*")));
                    }
                    extraCriteria += " and g.status IN( " + String.join(", ", committeeStatuses) + ") ";
                }
            } else if (type.equals("renegotiations")) {
                extraCriteria += " and g.status IN( " + PrequalificationStatus.RENEGOTIATION_AGENCY_LEAD.getValue().toString() + ") ";
            }
        }

        if (StringUtils.isNotBlank(extraCriteria)) {
            extraCriteria = extraCriteria.substring(4);
        }
        return extraCriteria;
    }

    private String resolveCommitteeGroupStatus(CodeValueData committeeValueData) {
        String name = committeeValueData.getName();

        String statusValues = "";
        switch (name) {
            case "A" -> statusValues = PrequalificationStatus.PRE_COMMITTEE_A_PENDING_APPROVAL.getValue().toString() + ", "
                    + PrequalificationStatus.PRE_COMMITTEE_A_PENDING_APPROVAL_WITH_EXCEPTIONS.getValue().toString() + ", "
                    + PrequalificationStatus.PRE_COMMITTEE_B_PENDING_APPROVAL.getValue().toString() + ", "
                    + PrequalificationStatus.PRE_COMMITTEE_B_PENDING_APPROVAL_WITH_EXCEPTIONS.getValue().toString();
            case "B" -> statusValues = PrequalificationStatus.PRE_COMMITTEE_B_PENDING_APPROVAL.getValue().toString() + ", "
                    + PrequalificationStatus.PRE_COMMITTEE_B_PENDING_APPROVAL_WITH_EXCEPTIONS.getValue().toString() + ", "
                    + PrequalificationStatus.PRE_COMMITTEE_C_PENDING_APPROVAL.getValue().toString() + ", "
                    + PrequalificationStatus.PRE_COMMITTEE_C_PENDING_APPROVAL_WITH_EXCEPTIONS.getValue().toString();
            case "C" -> statusValues = PrequalificationStatus.PRE_COMMITTEE_C_PENDING_APPROVAL.getValue().toString() + ", "
                    + PrequalificationStatus.PRE_COMMITTEE_C_PENDING_APPROVAL_WITH_EXCEPTIONS.getValue().toString() + ", "
                    + PrequalificationStatus.PRE_COMMITTEE_D_PENDING_APPROVAL.getValue().toString() + ", "
                    + PrequalificationStatus.PRE_COMMITTEE_D_PENDING_APPROVAL_WITH_EXCEPTIONS.getValue().toString();
            case "D" -> statusValues = PrequalificationStatus.PRE_COMMITTEE_D_PENDING_APPROVAL.getValue().toString() + ", "
                    + PrequalificationStatus.PRE_COMMITTEE_D_PENDING_APPROVAL_WITH_EXCEPTIONS.getValue().toString();
            default -> statusValues = PrequalificationStatus.INVALID.getValue().toString();
        }

        return statusValues;
    }

    private static final class PrequalificationsGroupMapper implements RowMapper<GroupPrequalificationData> {

        private final String schema;
        private final String grpSchema;
        private final String listFilterFrom;

        PrequalificationsGroupMapper() {
            this.listFilterFrom = """
                    FROM m_prequalification_group g
                    LEFT JOIN m_office moind ON moind.id = g.supervision_office_id
                    LEFT JOIN m_group pc ON pc.id = g.center_id
                    """;

            this.schema = """
                        g.id AS id,
                        g.prequalification_number AS prequalificationNumber,
                        g.STATUS,
                        (SELECT MIN(lg.id) FROM m_group lg WHERE lg.prequalification_id = g.id) AS linkedGroupId,
                        g.prequalification_duration AS prequalilficationTimespan,
                        g.comments,
                        g.created_at,
                        g.prequalification_type_enum AS prequalificationType,
                        sl.from_status AS previousStatus,
                        sl.sub_status AS substatus,
                        sl.comments AS latestComments,
                        assigned.username AS assignedUser,
                        CONCAT(assigned.firstname, ' ', assigned.lastname) AS assignedUserName,
                        sl.date_created AS statusChangedOn,
                        (SELECT COALESCE(SUM(mpgm.requested_amount), 0) FROM m_prequalification_group_members mpgm WHERE mpgm.group_id = g.id) AS totalRequestedAmount,
                        (SELECT COALESCE(SUM(mpgm.approved_amount), 0) FROM m_prequalification_group_members mpgm WHERE mpgm.group_id = g.id) AS totalApprovedAmount,
                        CASE
                            WHEN g.previous_prequalification IS NOT NULL THEN 'Recredito'
                            ELSE 'Nuevo'
                        END AS processType,
                        CASE
                            WHEN (SELECT COUNT(*) FROM m_prequalification_status_log mpsl WHERE mpsl.prequalification_id = g.id) > 0 THEN 'Reproceso'
                            ELSE 'Nuevo'
                        END AS processQuality,
                        CONCAT(mu.firstname, ' ', mu.lastname) AS statusChangedBy,
                        ma.NAME AS agencyName,
                        ma.id AS agencyId,
                        cg.display_name AS groupName,
                        g.group_name AS newGroupName,
                        g.group_id AS groupId,
                        pc.display_name AS centerName,
                        pc.id AS centerId,
                        lp.id AS productId,
                        fa.id AS facilitatorId,
                        CONCAT(fa.firstname, ' ', fa.lastname) AS facilitatorName,
                        lp.NAME AS productName,
                        au.firstname,
                        au.lastname,
                        COALESCE((SELECT COUNT(*) FROM m_checklist_validation_result mcvr WHERE mcvr.prequalification_id = g.id AND mcvr.validation_color_enum = 1), 0) AS greenValidationCount,
                        COALESCE((SELECT COUNT(*) FROM m_checklist_validation_result mcvr WHERE mcvr.prequalification_id = g.id AND mcvr.validation_color_enum = 2), 0) AS yellowValidationCount,
                        COALESCE((SELECT COUNT(*) FROM m_checklist_validation_result mcvr WHERE mcvr.prequalification_id = g.id AND mcvr.validation_color_enum = 3), 0) AS orangeValidationCount,
                        COALESCE((SELECT COUNT(*) FROM m_checklist_validation_result mcvr WHERE mcvr.prequalification_id = g.id AND mcvr.validation_color_enum = 4), 0) AS redValidationCount
                    FROM
                        m_prequalification_group g
                        INNER JOIN m_appuser au ON au.id = g.added_by
                        INNER JOIN m_product_loan lp ON g.product_id = lp.id
                        LEFT JOIN m_agency ma ON g.agency_id = ma.id
                        LEFT JOIN m_group cg ON cg.id = g.group_id
                        LEFT JOIN m_group pc ON pc.id = g.center_id
                        LEFT JOIN m_prequalification_status_log sl ON sl.id = (
                            SELECT MAX(psl.id)
                            FROM m_prequalification_status_log psl
                            WHERE psl.prequalification_id = g.id AND psl.to_status = g.status
                        )
                        LEFT JOIN m_appuser assigned ON assigned.id = sl.assigned_to
                        LEFT JOIN m_appuser mu ON mu.id = sl.updatedby_id
                        LEFT JOIN m_appuser fa ON fa.id = g.facilitator
                    """;

            this.grpSchema = """
                        g.id AS id,
                        g.prequalification_number AS prequalificationNumber,
                        g.status,
                        (SELECT MIN(lg.id) FROM m_group lg WHERE lg.prequalification_id = g.id) AS linkedGroupId,
                        g.prequalification_duration AS prequalilficationTimespan,
                        g.comments,
                        g.created_at,
                        g.prequalification_type_enum AS prequalificationType,
                        sl.from_status AS previousStatus,
                        sl.sub_status AS substatus,
                        sl.comments AS latestComments,
                        assigned.username AS assignedUser,
                        CONCAT(assigned.firstname, ' ', assigned.lastname) AS assignedUserName,
                        sl.date_created AS statusChangedOn,
                        (SELECT COALESCE(SUM(mpgm.requested_amount), 0) FROM m_prequalification_group_members mpgm WHERE mpgm.group_id = g.id) AS totalRequestedAmount,
                        (SELECT COALESCE(SUM(mpgm.approved_amount), 0) FROM m_prequalification_group_members mpgm WHERE mpgm.group_id = g.id) AS totalApprovedAmount,
                        CASE
                            WHEN g.previous_prequalification IS NOT NULL THEN 'Recredito'
                            ELSE 'Nuevo'
                        END AS processType,
                        CASE
                            WHEN (SELECT COUNT(*) FROM m_prequalification_status_log mpsl WHERE mpsl.prequalification_id = g.id AND mpsl.to_status = g.status) > 0 THEN 'Reproceso'
                            ELSE 'Nuevo'
                        END AS processQuality,
                        CONCAT(mu.firstname, ' ', mu.lastname) AS statusChangedBy,
                        ma.name AS agencyName,
                        ma.id AS agencyId,
                        cg.display_name AS groupName,
                        g.group_name AS newGroupName,
                        g.group_id AS groupId,
                        pc.display_name AS centerName,
                        pc.id AS centerId,
                        lp.id AS productId,
                        fa.id AS facilitatorId,
                        CONCAT(fa.firstname, ' ', fa.lastname) AS facilitatorName,
                        lp.name AS productName,
                        au.firstname,
                        au.lastname,
                        COALESCE((SELECT COUNT(*) FROM m_checklist_validation_result mcvr WHERE mcvr.prequalification_id = g.id AND mcvr.validation_color_enum = 1), 0) AS greenValidationCount,
                        COALESCE((SELECT COUNT(*) FROM m_checklist_validation_result mcvr WHERE mcvr.prequalification_id = g.id AND mcvr.validation_color_enum = 2), 0) AS yellowValidationCount,
                        COALESCE((SELECT COUNT(*) FROM m_checklist_validation_result mcvr WHERE mcvr.prequalification_id = g.id AND mcvr.validation_color_enum = 3), 0) AS orangeValidationCount,
                        COALESCE((SELECT COUNT(*) FROM m_checklist_validation_result mcvr WHERE mcvr.prequalification_id = g.id AND mcvr.validation_color_enum = 4), 0) AS redValidationCount
                    FROM
                        m_prequalification_group g
                        INNER JOIN m_appuser au ON au.id = g.added_by
                        INNER JOIN m_product_loan lp ON g.product_id = lp.id
                        LEFT JOIN m_agency ma ON g.agency_id = ma.id
                        LEFT JOIN m_group cg ON cg.id = g.group_id
                        LEFT JOIN m_group pc ON pc.id = g.center_id
                        LEFT JOIN m_prequalification_status_log sl ON sl.id = (
                            SELECT MAX(psl.id)
                            FROM m_prequalification_status_log psl
                            WHERE psl.prequalification_id = g.id AND psl.to_status = g.status
                        )
                        LEFT JOIN m_appuser assigned ON assigned.id = sl.assigned_to
                        LEFT JOIN m_appuser mu ON mu.id = sl.updatedby_id
                        LEFT JOIN m_appuser fa ON fa.id = g.facilitator
                    """;
        }

        public String schema() {
            return this.schema;
        }

        public String gpSchema() {
            return this.grpSchema;
        }

        public String listFilterFrom() {
            return this.listFilterFrom;
        }

        @Override
        public GroupPrequalificationData mapRow(final ResultSet rs, final int rowNum) throws SQLException {

            final Integer statusEnum = JdbcSupport.getInteger(rs, "status");
            final EnumOptionData status = PreQualificationsEnumerations.status(statusEnum);

            final Long id = JdbcSupport.getLong(rs, "id");
            final String prequalificationNumber = rs.getString("prequalificationNumber");
            String groupName = rs.getString("groupName");
            final String agencyName = rs.getString("agencyName");
            final String centerName = rs.getString("centerName");
            final Long groupId = rs.getLong("groupId");
            final String newGroupName = rs.getString("newGroupName");
            // final String portfolioName = rs.getString("portfolioName");
            final String productName = rs.getString("productName");
            final String comments = rs.getString("comments");
            final String latestComments = rs.getString("latestComments");
            final LocalDateTime createdAt = JdbcSupport.getLocalDateTime(rs, "created_at");

            final String addedBy = rs.getString("firstname") + " " + rs.getString("lastname");
            final Long agencyId = JdbcSupport.getLong(rs, "agencyId");
            final Long centerId = JdbcSupport.getLong(rs, "centerId");
            final Long productId = JdbcSupport.getLong(rs, "productId");
            final Long linkedGroupId = JdbcSupport.getLong(rs, "linkedGroupId");
            final Long facilitatorId = JdbcSupport.getLong(rs, "facilitatorId");
            final String facilitatorName = rs.getString("facilitatorName");
            final Long redValidationCount = rs.getLong("redValidationCount");
            final Long orangeValidationCount = rs.getLong("orangeValidationCount");
            final Long greenValidationCount = rs.getLong("greenValidationCount");
            final Long yellowValidationCount = rs.getLong("yellowValidationCount");
            final Long prequalilficationTimespan = rs.getLong("prequalilficationTimespan");
            final Integer previousStatus = rs.getInt("previousStatus");
            final String statusChangedBy = rs.getString("statusChangedBy");
            final LocalDate statusChangedOn = JdbcSupport.getLocalDate(rs, "statusChangedOn");
            final String processType = rs.getString("processType");
            final String processQuality = rs.getString("processQuality");
            final Integer substatus = rs.getInt("substatus");

            EnumOptionData substatusEnum = SubStatusEnumerations.status(substatus);
            final String assignedUser = rs.getString("assignedUser");
            final String assignedUserName = rs.getString("assignedUserName");
            final BigDecimal totalRequestedAmount = JdbcSupport.getBigDecimalDefaultToZeroIfNull(rs, "totalRequestedAmount");
            final BigDecimal totalApprovedAmount = JdbcSupport.getBigDecimalDefaultToZeroIfNull(rs, "totalApprovedAmount");

            if (StringUtils.isBlank(groupName)) {
                groupName = newGroupName;
            }
            EnumOptionData lastPrequalificationStatus = null;
            if (previousStatus != null) {
                lastPrequalificationStatus = PreQualificationsEnumerations.status(previousStatus);
            }

            final Integer prequalificationTypeEnum = JdbcSupport.getInteger(rs, "prequalificationType");
            final EnumOptionData prequalificationType = PreQualificationsEnumerations.prequalificationType(prequalificationTypeEnum);

            return GroupPrequalificationData.instance(id, prequalificationNumber, status, agencyName, null, centerName, groupName,
                    productName, addedBy, createdAt, comments, groupId, agencyId, centerId, productId, facilitatorId, facilitatorName,
                    greenValidationCount, yellowValidationCount, orangeValidationCount, redValidationCount, prequalilficationTimespan,
                    lastPrequalificationStatus, statusChangedBy, statusChangedOn, processType, processQuality, totalRequestedAmount,
                    totalApprovedAmount, prequalificationType, substatusEnum, assignedUser, assignedUserName, latestComments,
                    linkedGroupId);

        }
    }

    private static final class PrequalificationsGroupMappingsMapper implements RowMapper<GroupPrequalificationData> {

        private final String schema;

        PrequalificationsGroupMappingsMapper() {
            this.schema = " PG.id AS id, PG.prequalification_number AS prequalificationNumber, PG.group_name AS groupName, "
                    + "PG.status, LP.name AS productName, " + "PG.created_at, AU.firstname, AU.lastname, MG.id AS groupId "
                    + "from m_group_prequalification_relationship GR " + "inner join m_group MG on MG.id = GR.group_id "
                    + "inner join m_prequalification_group PG on PG.id = GR.prequalification_id "
                    + "inner join m_product_loan LP on LP.id = PG.product_id " + "INNER JOIN m_appuser AU ON AU.id = PG.added_by " + "";
        }

        public String schema() {
            return this.schema;
        }

        @Override
        public GroupPrequalificationData mapRow(final ResultSet rs, final int rowNum) throws SQLException {
            final Integer statusEnum = JdbcSupport.getInteger(rs, "status");
            final EnumOptionData status = PreQualificationsEnumerations.status(statusEnum);
            final Long id = JdbcSupport.getLong(rs, "id");
            final Long groupId = JdbcSupport.getLong(rs, "groupId");
            final String prequalificationNumber = rs.getString("prequalificationNumber");
            String groupName = rs.getString("groupName");
            final String productName = rs.getString("productName");
            final LocalDateTime createdAt = JdbcSupport.getLocalDateTime(rs, "created_at");
            final String addedBy = rs.getString("firstname") + " " + rs.getString("lastname");
            return GroupPrequalificationData.simpeGroupData(id, prequalificationNumber, status, groupName, productName, addedBy, createdAt,
                    groupId);

        }
    }

    public static final class PrequalificationIndividualMappingsMapper implements RowMapper<GroupPrequalificationData> {

        private final String schema;

        public PrequalificationIndividualMappingsMapper() {
            this.schema = """
                    mpg.id AS id, mpg.prequalification_number AS prequalificationNumber, mpg.group_name AS groupName, mpg.status AS status,
                    mpl.name AS productName, mpg.created_at, ma.firstname, ma.lastname, mg.id as groupId, mpg.prequalification_type_enum as prequalificationType
                    FROM m_prequalification_group mpg
                    INNER JOIN m_product_loan mpl ON mpl.id = mpg.product_id
                    INNER JOIN m_prequalification_group_members mpgm ON mpgm.group_id = mpg.id
                    INNER JOIN m_client mc ON mc.dpi = mpgm.dpi
                    LEFT JOIN m_group mg ON mg.prequalification_id = mpg.id
                    LEFT JOIN m_appuser ma ON ma.id = mpg.added_by
                    """;
        }

        public String schema() {
            return this.schema;
        }

        @Override
        public GroupPrequalificationData mapRow(final ResultSet rs, final int rowNum) throws SQLException {
            final Integer statusEnum = JdbcSupport.getInteger(rs, "status");
            final EnumOptionData status = PreQualificationsEnumerations.status(statusEnum);
            final Long id = JdbcSupport.getLong(rs, "id");
            final Long groupId = JdbcSupport.getLong(rs, "groupId");
            final String prequalificationNumber = rs.getString("prequalificationNumber");
            String groupName = rs.getString("groupName");
            final String productName = rs.getString("productName");
            final LocalDateTime createdAt = JdbcSupport.getLocalDateTime(rs, "created_at");
            final String addedBy = rs.getString("firstname") + " " + rs.getString("lastname");
            final Integer prequalificationTypeEnum = JdbcSupport.getInteger(rs, "prequalificationType");
            final EnumOptionData prequalificationType = PreQualificationsEnumerations.prequalificationType(prequalificationTypeEnum);
            GroupPrequalificationData prequalificationData = GroupPrequalificationData.simpeGroupData(id, prequalificationNumber, status,
                    groupName, productName, addedBy, createdAt, groupId);
            prequalificationData.setPrequalificationType(prequalificationType);
            return prequalificationData;
        }
    }

    private static final class PrequalificationsMemberMapper implements RowMapper<MemberPrequalificationData> {

        private final String schema;
        private final String detailSchema;

        PrequalificationsMemberMapper() {
            this.schema = """
                    	m.id AS id,
                    	m.name,
                    	ml.id as loanId,
                    	m.status,
                    	m.comments as comments,
                    	m.agency_bureau_status as agencyBureauStatus,
                    	m.is_president as groupPresident,
                    	m.dpi,
                    	mc.id AS clientId,
                    	m.dob,
                    	m.buro_check_status as buroCheckStatus,
                    	m.requested_amount AS requestedAmount,
                    	m.approved_amount AS approvedAmount,
                    	m.original_amount AS originalAmount,
                    	COALESCE((SELECT sum(principal_disbursed_derived) FROM m_loan WHERE client_id = mc.id), 0) AS totalLoanAmount,
                    	COALESCE((SELECT sum(total_outstanding_derived) FROM m_loan WHERE client_id = mc.id), 0) AS totalLoanBalance,
                    	COALESCE((SELECT sum(mloan.total_outstanding_derived) FROM m_loan mloan INNER JOIN m_guarantor mg ON mg.loan_id = mloan.id WHERE mg.entity_id = mc.id), 0) AS totalGuaranteedLoanBalance,
                    	COALESCE((SELECT max(loan_counter) FROM m_loan WHERE client_id = mc.id), 0) AS noOfCycles,
                    	0 AS additionalCreditsCount,
                    	0 AS additionalCreditsSum,
                    	m.buro_nombre AS nombre,
                    	m.buro_id_tipo AS tipo,
                    	m.buro_id_numero as numero,
                    	m.buro_id_estado as estado,
                    	m.buro_fecha AS fecha,
                    	m.buro_cuentas AS cuentas,
                    	m.buro_resumen AS resumen,
                    	COALESCE((SELECT count(*) FROM m_document d WHERE d.parent_entity_id = m.group_id AND d.name LIKE CONCAT('%', m.dpi, '%')), 0) AS documentCount,
                    	COALESCE(blacklistStats.blacklistCount, 0) AS blacklistCount,
                    	COALESCE(blacklistStats.activeBlacklistCount, 0) AS activeBlacklistCount,
                    	COALESCE(blacklistStats.inActiveBlacklistCount, 0) AS inActiveBlacklistCount,
                    	m.work_with_puente AS puente,
                    	COALESCE(validationStats.greenValidationCount, 0) AS greenValidationCount,
                    	COALESCE(validationStats.yellowValidationCount, 0) AS yellowValidationCount,
                    	COALESCE(validationStats.orangeValidationCount, 0) AS orangeValidationCount,
                    	COALESCE(validationStats.redValidationCount, 0) AS redValidationCount
                    FROM
                    	m_prequalification_group_members m
                    LEFT JOIN m_client mc ON mc.dpi = m.dpi
                    LEFT JOIN m_loan ml ON ml.prequalification_id = m.group_id AND ml.client_id = mc.id
                    LEFT JOIN (
                        SELECT
                            b.dpi,
                            COUNT(*) AS blacklistCount,
                            SUM(CASE WHEN b.status = 200 THEN 1 ELSE 0 END) AS activeBlacklistCount,
                            SUM(CASE WHEN b.status = 100 THEN 1 ELSE 0 END) AS inActiveBlacklistCount
                        FROM m_client_blacklist b
                        GROUP BY b.dpi
                    ) blacklistStats ON blacklistStats.dpi = m.dpi
                    LEFT JOIN (
                        SELECT
                            mcvr.prequalification_member_id,
                            SUM(CASE WHEN mcvr.validation_color_enum = 1 THEN 1 ELSE 0 END) AS greenValidationCount,
                            SUM(CASE WHEN mcvr.validation_color_enum = 2 THEN 1 ELSE 0 END) AS yellowValidationCount,
                            SUM(CASE WHEN mcvr.validation_color_enum = 3 THEN 1 ELSE 0 END) AS orangeValidationCount,
                            SUM(CASE WHEN mcvr.validation_color_enum = 4 THEN 1 ELSE 0 END) AS redValidationCount
                        FROM m_checklist_validation_result mcvr
                        WHERE mcvr.prequalification_type = 1
                        GROUP BY mcvr.prequalification_member_id
                    ) validationStats ON validationStats.prequalification_member_id = m.id
                    """;

            this.detailSchema = """
                    	m.id AS id,
                    	m.name,
                    	ml.id as loanId,
                    	m.status,
                    	m.comments as comments,
                    	m.agency_bureau_status as agencyBureauStatus,
                    	m.is_president as groupPresident,
                    	m.dpi,
                    	mc.id AS clientId,
                    	m.dob,
                    	m.buro_check_status as buroCheckStatus,
                    	m.requested_amount AS requestedAmount,
                    	m.approved_amount AS approvedAmount,
                    	m.original_amount AS originalAmount,
                    	COALESCE(loanStats.totalLoanAmount, 0) AS totalLoanAmount,
                    	COALESCE(loanStats.totalLoanBalance, 0) AS totalLoanBalance,
                    	COALESCE(guarStats.totalGuaranteedLoanBalance, 0) AS totalGuaranteedLoanBalance,
                    	COALESCE(loanStats.noOfCycles, 0) AS noOfCycles,
                    	0 AS additionalCreditsCount,
                    	0 AS additionalCreditsSum,
                    	m.buro_nombre AS nombre,
                    	m.buro_id_tipo AS tipo,
                    	m.buro_id_numero as numero,
                    	m.buro_id_estado as estado,
                    	m.buro_fecha AS fecha,
                    	m.buro_cuentas AS cuentas,
                    	m.buro_resumen AS resumen,
                    	COALESCE((SELECT count(*) FROM m_document d WHERE d.parent_entity_id = m.group_id AND d.name LIKE CONCAT('%', m.dpi, '%')), 0) AS documentCount,
                    	COALESCE(blacklistStats.blacklistCount, 0) AS blacklistCount,
                    	COALESCE(blacklistStats.activeBlacklistCount, 0) AS activeBlacklistCount,
                    	COALESCE(blacklistStats.inActiveBlacklistCount, 0) AS inActiveBlacklistCount,
                    	m.work_with_puente AS puente,
                    	COALESCE(validationStats.greenValidationCount, 0) AS greenValidationCount,
                    	COALESCE(validationStats.yellowValidationCount, 0) AS yellowValidationCount,
                    	COALESCE(validationStats.orangeValidationCount, 0) AS orangeValidationCount,
                    	COALESCE(validationStats.redValidationCount, 0) AS redValidationCount
                    FROM
                    	m_prequalification_group_members m
                    LEFT JOIN m_client mc ON mc.dpi = m.dpi
                    LEFT JOIN m_loan ml ON ml.prequalification_id = m.group_id AND ml.client_id = mc.id
                    LEFT JOIN (
                        SELECT
                            l.client_id,
                            COALESCE(SUM(l.principal_disbursed_derived), 0) AS totalLoanAmount,
                            COALESCE(SUM(l.total_outstanding_derived), 0) AS totalLoanBalance,
                            COALESCE(MAX(l.loan_counter), 0) AS noOfCycles
                        FROM m_loan l
                        WHERE l.client_id IN (
                            SELECT mc2.id
                            FROM m_prequalification_group_members m2
                            INNER JOIN m_client mc2 ON mc2.dpi = m2.dpi
                            WHERE m2.group_id = ?
                        )
                        GROUP BY l.client_id
                    ) loanStats ON loanStats.client_id = mc.id
                    LEFT JOIN (
                        SELECT
                            mg.entity_id AS client_id,
                            COALESCE(SUM(mloan.total_outstanding_derived), 0) AS totalGuaranteedLoanBalance
                        FROM m_loan mloan
                        INNER JOIN m_guarantor mg ON mg.loan_id = mloan.id
                        WHERE mg.entity_id IN (
                            SELECT mc2.id
                            FROM m_prequalification_group_members m2
                            INNER JOIN m_client mc2 ON mc2.dpi = m2.dpi
                            WHERE m2.group_id = ?
                        )
                        GROUP BY mg.entity_id
                    ) guarStats ON guarStats.client_id = mc.id
                    LEFT JOIN (
                        SELECT
                            b.dpi,
                            COUNT(*) AS blacklistCount,
                            SUM(CASE WHEN b.status = 200 THEN 1 ELSE 0 END) AS activeBlacklistCount,
                            SUM(CASE WHEN b.status = 100 THEN 1 ELSE 0 END) AS inActiveBlacklistCount
                        FROM m_client_blacklist b
                        WHERE b.dpi IN (
                            SELECT m2.dpi FROM m_prequalification_group_members m2 WHERE m2.group_id = ?
                        )
                        GROUP BY b.dpi
                    ) blacklistStats ON blacklistStats.dpi = m.dpi
                    LEFT JOIN (
                        SELECT
                            mcvr.prequalification_member_id,
                            SUM(CASE WHEN mcvr.validation_color_enum = 1 THEN 1 ELSE 0 END) AS greenValidationCount,
                            SUM(CASE WHEN mcvr.validation_color_enum = 2 THEN 1 ELSE 0 END) AS yellowValidationCount,
                            SUM(CASE WHEN mcvr.validation_color_enum = 3 THEN 1 ELSE 0 END) AS orangeValidationCount,
                            SUM(CASE WHEN mcvr.validation_color_enum = 4 THEN 1 ELSE 0 END) AS redValidationCount
                        FROM m_checklist_validation_result mcvr
                        WHERE mcvr.prequalification_type = 1
                          AND mcvr.prequalification_id = ?
                        GROUP BY mcvr.prequalification_member_id
                    ) validationStats ON validationStats.prequalification_member_id = m.id
                    """;
        }

        public String schema() {
            return this.schema;
        }

        public String detailSchema() {
            return this.detailSchema;
        }

        @Override
        public MemberPrequalificationData mapRow(final ResultSet rs, final int rowNum) throws SQLException {

            final Integer statusEnum = JdbcSupport.getInteger(rs, "status");
            final EnumOptionData status = PreQualificationsMemberEnumerations.status(statusEnum);
            final Integer bureauStatus = rs.getInt("buroCheckStatus");
            EnumOptionData bureauCheckStatus = BuroCheckClassification.status(BuroCheckClassification.fromInt(bureauStatus).getId());
            final Long id = JdbcSupport.getLong(rs, "id");
            final String name = rs.getString("name");
            final String nombre = rs.getString("nombre");
            final String tipo = rs.getString("tipo");
            final String numero = rs.getString("numero");
            final String estado = rs.getString("estado");
            final LocalDateTime fecha = JdbcSupport.getLocalDateTime(rs, "fecha");
            final String cuentas = rs.getString("cuentas");
            final String resumen = rs.getString("resumen");
            final BuroData buroData = BuroData.builder().nombre(nombre).tipo(tipo).numero(numero).estado(estado).fecha(fecha)
                    .cuentas(cuentas).resumen(resumen).classification(bureauCheckStatus).build();
            final String dpi = rs.getString("dpi");
            final BigDecimal requestedAmount = rs.getBigDecimal("requestedAmount");
            final BigDecimal approvedAmount = rs.getBigDecimal("approvedAmount");
            final BigDecimal originalAmount = rs.getBigDecimal("originalAmount");
            final String puente = rs.getString("puente");
            final String comments = rs.getString("comments");
            final String agencyBureauStatus = rs.getString("agencyBureauStatus");
            final Long blacklistCount = rs.getLong("blacklistCount");
            final Long activeBlacklistCount = rs.getLong("activeBlacklistCount");
            final Long inActiveBlacklistCount = rs.getLong("inActiveBlacklistCount");
            final LocalDate dob = JdbcSupport.getLocalDate(rs, "dob");
            final BigDecimal totalLoanAmount = rs.getBigDecimal("totalLoanAmount");
            final BigDecimal totalLoanBalance = rs.getBigDecimal("totalLoanBalance");
            final BigDecimal totalGuaranteedLoanBalance = rs.getBigDecimal("totalGuaranteedLoanBalance");
            final Long noOfCycles = rs.getLong("noOfCycles");
            final Long additionalCreditsCount = rs.getLong("additionalCreditsCount");
            final BigDecimal additionalCreditsSum = rs.getBigDecimal("additionalCreditsSum");
            final Long redValidationCount = rs.getLong("redValidationCount");
            final Long orangeValidationCount = rs.getLong("orangeValidationCount");
            final Long greenValidationCount = rs.getLong("greenValidationCount");
            final Long yellowValidationCount = rs.getLong("yellowValidationCount");
            final Long clientId = rs.getLong("clientId");
            final Long documentCount = rs.getLong("documentCount");
            final Long loanId = JdbcSupport.getLong(rs, "loanId");
            final Boolean groupPresident = rs.getBoolean("groupPresident");
            MemberPrequalificationData memberPrequalificationData = MemberPrequalificationData.instance(id, name, dpi, dob, puente,
                    requestedAmount, status, blacklistCount, totalLoanAmount, totalLoanBalance, totalGuaranteedLoanBalance, noOfCycles,
                    additionalCreditsCount, additionalCreditsSum, activeBlacklistCount, inActiveBlacklistCount, greenValidationCount,
                    yellowValidationCount, orangeValidationCount, redValidationCount, bureauCheckStatus, approvedAmount, groupPresident,
                    originalAmount, comments, agencyBureauStatus);
            memberPrequalificationData.setBuroData(buroData);
            memberPrequalificationData.setClientId(clientId);
            memberPrequalificationData.setDocumentCount(documentCount);
            memberPrequalificationData.setLoanId(loanId);
            return memberPrequalificationData;
        }
    }
}
