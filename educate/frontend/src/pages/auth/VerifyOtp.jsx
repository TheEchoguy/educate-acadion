import { useState, useEffect } from "react";
import { useNavigate } from "react-router-dom";
import toast, { Toaster } from "react-hot-toast";
import { verifyOtp, resendOtp } from "../../services/authService";
import "./VerifyOtp.css";

function VerifyOtp() {
  const navigate = useNavigate();
  const [otp, setOtp] = useState("");
  const [loading, setLoading] = useState(false);
  const [resending, setResending] = useState(false);
  const [countdown, setCountdown] = useState(0);
  const [isVerified, setIsVerified] = useState(false);

  const email = localStorage.getItem("otpEmail");

  useEffect(() => {
    let timer;
    if (countdown > 0) {
      timer = setTimeout(() => setCountdown(countdown - 1), 1000);
    }
    return () => clearTimeout(timer);
  }, [countdown]);

  const handleSubmit = async (e) => {
    e.preventDefault();

    try {
      setLoading(true);
      const response = await verifyOtp({
        email,
        otp,
      });

      setIsVerified(true);
      localStorage.removeItem("otpEmail");
      toast.success(response || "OTP Verified Successfully!");

      // After OTP verification, redirect to Login Page with pending approval notice
      setTimeout(() => {
        navigate("/login?pendingApproval=true");
      }, 2500);
    } catch (error) {
      toast.error(
        error.response?.data || "OTP Verification Failed. Please try again."
      );
    } finally {
      setLoading(false);
    }
  };

  const handleResendOtp = async () => {
    if (!email) {
      toast.error("Registered email not found. Please register again.");
      return;
    }

    try {
      setResending(true);
      const result = await resendOtp(email);
      toast.success(result.message || "A new OTP has been sent to your email inbox!");
      setCountdown(30);
    } catch (error) {
      toast.error(
        error.response?.data || "Failed to resend OTP. Please try again."
      );
    } finally {
      setResending(false);
    }
  };

  return (
    <div className="verify-page">
      <Toaster position="top-right" />

      {/* FLOATING BACKGROUND GLOW ORBS */}
      <div className="glow-orb orb-1" />
      <div className="glow-orb orb-2" />

      <div className="verify-card">
        <div className="verify-badge">🔐 EMAIL OTP VERIFICATION</div>

        {isVerified ? (
          <div className="verified-success-box">
            <div className="success-icon-check">✅</div>
            <h2>OTP Verified Successfully!</h2>
            <p className="approval-notice-text">
              Your email has been verified. Your account is now awaiting <strong>Administrator Approval</strong>.
            </p>
            <div className="info-banner-amber">
              <span>⏳ Please wait for admin approval before logging in. You will receive an email notification once approved.</span>
            </div>
            <p className="redirecting-text">Redirecting to Login page...</p>
          </div>
        ) : (
          <>
            <h1>Verify Security OTP</h1>
            <p className="sub-heading">
              Enter the 6-digit One-Time Password sent to <span className="highlight-email">{email || "your registered email"}</span>
            </p>

            <div className="otp-info-message">
              <span>ℹ️ After verifying OTP, your account will be sent for Admin verification before login access is granted.</span>
            </div>

            <form onSubmit={handleSubmit}>
              <div className="input-group">
                <input
                  type="text"
                  placeholder="Enter 6-Digit OTP"
                  value={otp}
                  onChange={(e) => setOtp(e.target.value)}
                  maxLength={6}
                  required
                  className="otp-input-field"
                />
              </div>

              <button type="submit" className="verify-submit-btn" disabled={loading}>
                {loading ? "Verifying OTP..." : "Verify OTP & Submit"}
              </button>
            </form>

            <div style={{ marginTop: "18px", textAlign: "center" }}>
              <button
                type="button"
                onClick={handleResendOtp}
                disabled={resending || countdown > 0}
                style={{
                  background: "transparent",
                  border: "none",
                  color: countdown > 0 ? "#64748b" : "#818cf8",
                  fontSize: "13px",
                  cursor: countdown > 0 ? "not-allowed" : "pointer",
                  textDecoration: "underline",
                  padding: "4px 8px"
                }}
              >
                {resending
                  ? "Sending new OTP..."
                  : countdown > 0
                  ? `Resend OTP in ${countdown}s`
                  : "Didn't receive email? Resend OTP"}
              </button>
            </div>
          </>
        )}
      </div>
    </div>
  );
}

export default VerifyOtp;
