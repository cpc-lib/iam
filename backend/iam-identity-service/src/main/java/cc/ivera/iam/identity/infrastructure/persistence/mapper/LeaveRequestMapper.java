package cc.ivera.iam.identity.infrastructure.persistence.mapper;

import cc.ivera.iam.identity.infrastructure.persistence.row.LeaveRequestRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

@Mapper
public interface LeaveRequestMapper {

    int insertLeaveRequest(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("applicantUserId") long applicantUserId,
            @Param("applicantDepartmentId") Long applicantDepartmentId,
            @Param("leaveType") String leaveType,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("workingDays") int workingDays,
            @Param("reason") String reason,
            @Param("status") String status,
            @Param("version") long version,
            @Param("now") Instant now);

    LeaveRequestRow selectLeaveRequestById(
            @Param("tenantId") long tenantId,
            @Param("id") long id);

    List<LeaveRequestRow> listLeaveRequests(
            @Param("tenantId") long tenantId,
            @Param("applicantUserId") Long applicantUserId,
            @Param("status") String status,
            @Param("offset") int offset,
            @Param("limit") int limit);

    long countLeaveRequests(
            @Param("tenantId") long tenantId,
            @Param("applicantUserId") Long applicantUserId,
            @Param("status") String status);

    int updateLeaveRequestStatus(
            @Param("tenantId") long tenantId,
            @Param("id") long id,
            @Param("status") String status,
            @Param("expectedVersion") long expectedVersion,
            @Param("now") Instant now);
}
