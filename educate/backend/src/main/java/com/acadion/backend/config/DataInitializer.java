package com.acadion.backend.config;

import com.acadion.backend.entity.Role;
import com.acadion.backend.entity.User;
import com.acadion.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
@Slf4j
public class DataInitializer implements CommandLineRunner {

    private final UserRepository userRepository;
    private final BCryptPasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) {
        seedAdmin();
        seedTeacher();
        seedStudent();
    }

    private void seedAdmin() {
        User admin = userRepository.findByEmail("admin@acadion.com").orElse(null);
        if (admin == null) {
            admin = User.builder()
                    .name("Acadion Admin")
                    .email("admin@acadion.com")
                    .role(Role.ADMIN)
                    .createdAt(LocalDateTime.now())
                    .build();
        }
        admin.setPassword(passwordEncoder.encode("Admin@123"));
        admin.setVerified(true);
        admin.setApproved(true);
        admin.setBanned(false);
        userRepository.save(admin);
        log.info(">>> [DATA INITIALIZER] Admin account ready: admin@acadion.com / Admin@123");
    }

    private void seedTeacher() {
        User teacher = userRepository.findByEmail("teacher@acadion.com").orElse(null);
        if (teacher == null) {
            teacher = User.builder()
                    .name("Dr. Alan Turing")
                    .email("teacher@acadion.com")
                    .role(Role.TEACHER)
                    .employeeId("EMP1001")
                    .designation("Associate Professor")
                    .teacherDepartment("Computer Science and Engineering")
                    .qualification("Ph.D in Computer Science")
                    .experienceYears("12")
                    .cabinRoom("CS-302")
                    .collegeName("R.V. College of Engineering")
                    .createdAt(LocalDateTime.now())
                    .build();
        }
        teacher.setPassword(passwordEncoder.encode("Teacher@123"));
        teacher.setVerified(true);
        teacher.setApproved(true);
        teacher.setBanned(false);
        userRepository.save(teacher);
        log.info(">>> [DATA INITIALIZER] Teacher account ready: teacher@acadion.com / Teacher@123");
    }

    private void seedStudent() {
        User student = userRepository.findByEmail("student@acadion.com").orElse(null);
        if (student == null) {
            student = User.builder()
                    .name("Alex Mercer")
                    .email("student@acadion.com")
                    .role(Role.STUDENT)
                    .usn("1RV21CS001")
                    .semester(5)
                    .studentDepartment("Computer Science and Engineering")
                    .academicBatch("2021-2025")
                    .collegeName("R.V. College of Engineering")
                    .createdAt(LocalDateTime.now())
                    .build();
        }
        student.setPassword(passwordEncoder.encode("Student@123"));
        student.setVerified(true);
        student.setApproved(true);
        student.setBanned(false);
        userRepository.save(student);
        log.info(">>> [DATA INITIALIZER] Student account ready: student@acadion.com (USN: 1RV21CS001) / Student@123");
    }
}
