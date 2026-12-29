package model;

import DTO.DepartmentDTO;
import java.sql.SQLException;

public final class Department {
    private Department() {}

    public static boolean create(long facultyId, String name) throws SQLException {
        String sql = "INSERT INTO departments (faculty_id, name) VALUES (?, ?)";
        try (var connection = DatabaseConnection.getConnection();
             var statement = connection.prepareStatement(sql)) {
            statement.setLong(1, facultyId);
            statement.setString(2, name);
            return statement.executeUpdate() == 1;
        }
    }

    public static boolean update(DepartmentDTO department) throws SQLException {
        // Keep the department ID so existing user profiles follow a faculty move.
        String sql = "UPDATE departments SET name = ?, faculty_id = ? WHERE id = ?";
        try (var connection = DatabaseConnection.getConnection();
             var statement = connection.prepareStatement(sql)) {
            statement.setString(1, department.name());
            statement.setLong(2, department.facultyId());
            statement.setLong(3, department.id());
            return statement.executeUpdate() == 1;
        }
    }

    public static boolean delete(long id) throws SQLException {
        try (var connection = DatabaseConnection.getConnection();
             var statement = connection.prepareStatement("DELETE FROM departments WHERE id = ?")) {
            statement.setLong(1, id);
            return statement.executeUpdate() == 1;
        }
    }
}
