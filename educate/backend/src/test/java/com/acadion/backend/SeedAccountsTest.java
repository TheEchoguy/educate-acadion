package com.acadion.backend;

import com.acadion.backend.config.DataInitializer;
import com.acadion.backend.entity.User;
import com.acadion.backend.repository.UserRepository;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Disabled("Manual seed utility — run when re-populating test users")
class SeedAccountsTest {

    @Autowired
    private DataInitializer dataInitializer;

    @Autowired
    private UserRepository userRepository;

    @Test
    void seedAllAccounts() {
        dataInitializer.run();

        User admin = userRepository.findByEmail("admin@acadion.com").orElse(null);
        assertNotNull(admin, "Admin account must exist");
        assertTrue(admin.isVerified() && admin.isApproved(), "Admin must be verified and approved");

        User teacher = userRepository.findByEmail("teacher@acadion.com").orElse(null);
        assertNotNull(teacher, "Teacher account must exist");
        assertTrue(teacher.isVerified() && teacher.isApproved(), "Teacher must be verified and approved");

        User student = userRepository.findByEmail("student@acadion.com").orElse(null);
        assertNotNull(student, "Student account must exist");
        assertTrue(student.isVerified() && student.isApproved(), "Student must be verified and approved");

        System.out.println(">>> SEED SUCCESS: All test accounts (Admin, Teacher, Student) verified in MongoDB!");
    }
}
