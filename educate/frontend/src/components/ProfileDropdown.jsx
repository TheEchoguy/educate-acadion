import { useState, useEffect } from "react";
import { useNavigate } from "react-router-dom";
import { getMyProfile } from "../services/profileService";
import "./ProfileDropdown.css";

function ProfileDropdown() {
  const navigate = useNavigate();

  const [userInfo, setUserInfo] = useState(() => ({
    name: sessionStorage.getItem("name") || localStorage.getItem("name") || "User",
    role: sessionStorage.getItem("role") || localStorage.getItem("role") || "STUDENT",
    semester: sessionStorage.getItem("semester") || localStorage.getItem("semester") || "",
    profilePicture: sessionStorage.getItem("profilePicture") || localStorage.getItem("profilePicture") || "",
  }));

  const isStudent = userInfo.role === "STUDENT";
  const isTeacher = userInfo.role === "TEACHER";

  useEffect(() => {
    const syncFromStorage = () => {
      setUserInfo({
        name: sessionStorage.getItem("name") || localStorage.getItem("name") || "User",
        role: sessionStorage.getItem("role") || localStorage.getItem("role") || "STUDENT",
        semester: sessionStorage.getItem("semester") || localStorage.getItem("semester") || "",
        profilePicture: sessionStorage.getItem("profilePicture") || localStorage.getItem("profilePicture") || "",
      });
    };

    const handleProfileUpdate = (e) => {
      if (e?.detail) {
        setUserInfo((prev) => ({
          ...prev,
          name: e.detail.name || prev.name,
          semester: e.detail.semester != null ? String(e.detail.semester) : prev.semester,
          profilePicture: e.detail.profilePicture || prev.profilePicture,
        }));
      } else {
        syncFromStorage();
      }
    };

    window.addEventListener("storage", syncFromStorage);
    window.addEventListener("profileUpdated", handleProfileUpdate);

    // Fetch active profile on mount if token exists to ensure semester and info are 100% dynamic
    const token = sessionStorage.getItem("token") || localStorage.getItem("token");
    if (token && isStudent) {
      getMyProfile()
        .then((data) => {
          if (data) {
            if (data.semester != null && data.semester !== "") {
              sessionStorage.setItem("semester", String(data.semester));
              localStorage.setItem("semester", String(data.semester));
            }
            if (data.name) {
              sessionStorage.setItem("name", data.name);
              localStorage.setItem("name", data.name);
            }
            if (data.profilePicture) {
              sessionStorage.setItem("profilePicture", data.profilePicture);
              localStorage.setItem("profilePicture", data.profilePicture);
            }
            setUserInfo((prev) => ({
              ...prev,
              name: data.name || prev.name,
              semester: data.semester != null ? String(data.semester) : prev.semester,
              profilePicture: data.profilePicture || prev.profilePicture,
            }));
          }
        })
        .catch(() => {
          // silently ignore network issues
        });
    }

    return () => {
      window.removeEventListener("storage", syncFromStorage);
      window.removeEventListener("profileUpdated", handleProfileUpdate);
    };
  }, [isStudent]);

  const getInitials = (n) => {
    if (!n) return "U";
    const parts = n.trim().split(" ");
    if (parts.length === 1) return parts[0].charAt(0).toUpperCase();
    return (parts[0].charAt(0) + parts[parts.length - 1].charAt(0)).toUpperCase();
  };

  const handleLogout = () => {
    localStorage.clear();
    sessionStorage.clear();
    navigate("/login");
  };

  const handleGoToProfile = () => {
    if (isStudent) {
      navigate("/student/profile");
    } else if (isTeacher) {
      navigate("/teacher/profile");
    } else {
      navigate("/admin/dashboard");
    }
  };

  return (
    <div className="topbar-user-cluster">
      {/* 1. Direct Profile Pill */}
      <button
        type="button"
        className="profile-pill-btn"
        onClick={handleGoToProfile}
        title="Click to view & edit your profile"
      >
        <div className="pill-avatar">
          {userInfo.profilePicture ? (
            <img src={userInfo.profilePicture} alt={userInfo.name} className="pill-img" />
          ) : (
            <span className="pill-initials">{getInitials(userInfo.name)}</span>
          )}
        </div>

        <div className="pill-info">
          <span className="pill-name">{userInfo.name}</span>
          <span className="pill-role">
            {isStudent
              ? userInfo.semester
                ? `Student • Sem ${userInfo.semester}`
                : "Student Member"
              : isTeacher
              ? "Faculty Member"
              : "Administrator"}
          </span>
        </div>
      </button>

      {/* 2. Separate Distinct Logout Button */}
      <button
        type="button"
        className="topbar-logout-btn"
        onClick={handleLogout}
        title="Log out of your account"
      >
        Logout
      </button>
    </div>
  );
}

export default ProfileDropdown;
