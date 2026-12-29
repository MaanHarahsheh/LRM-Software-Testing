package DTO;

import java.util.Objects;

/** Registration details that can safely be passed between layers. */
public final class UserDTO {
    // Each object keeps its own values. The constructor assigns each field once.
    private final String fullName;
    private final String email;
    private final String universityId;
    private final long facultyId;
    private final long departmentId;

    public UserDTO(String fullName, String email, String universityId,
                   long facultyId, long departmentId) {
        this.fullName = fullName;
        this.email = email;
        this.universityId = universityId;
        this.facultyId = facultyId;
        this.departmentId = departmentId;
    }

    // These accessors keep the method names used by the model and JSP pages.
    public String fullName() {
        return fullName;
    }

    public String email() {
        return email;
    }

    public String universityId() {
        return universityId;
    }

    public long facultyId() {
        return facultyId;
    }

    public long departmentId() {
        return departmentId;
    }

    // Two UserDTO objects are equal when all their field values match.
    @Override
    public boolean equals(Object other) {
        if (!(other instanceof UserDTO that)) {
            return false;
        }
        return Objects.equals(fullName, that.fullName)
                && Objects.equals(email, that.email)
                && Objects.equals(universityId, that.universityId)
                && facultyId == that.facultyId
                && departmentId == that.departmentId;
    }

    // Combine the same fields in declaration order so equal objects have equal hashes.
    @Override
    public int hashCode() {
        int result = Objects.hashCode(fullName);
        result = 31 * result + Objects.hashCode(email);
        result = 31 * result + Objects.hashCode(universityId);
        result = 31 * result + Long.hashCode(facultyId);
        result = 31 * result + Long.hashCode(departmentId);
        return result;
    }

    // Keep the record's readable format when printing the object.
    @Override
    public String toString() {
        return "UserDTO[fullName=" + fullName
                + ", email=" + email
                + ", universityId=" + universityId
                + ", facultyId=" + facultyId
                + ", departmentId=" + departmentId + "]";
    }
}
