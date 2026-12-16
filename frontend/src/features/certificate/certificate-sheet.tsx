"use client";

import { forwardRef } from "react";
import styles from "./certificate-sheet.module.css";

export interface CertificateSheetProps {
  studentName: string;
  courseTitle: string;
  instructorName: string;
  certificateNumber: string;
  issuedAt: string;
  qrCodeDataUrl?: string;
  verificationUrl?: string;
}

function formatDate(value: string) {
  try {
    return new Intl.DateTimeFormat("vi-VN", { dateStyle: "long" }).format(new Date(value));
  } catch {
    return value;
  }
}

function computeShortHash(certNum: string, student: string, course: string, date: string): string {
  const str = `${certNum}|${student}|${course}|${date}`;
  let hash = 0;
  for (let i = 0; i < str.length; i++) {
    hash = (hash << 5) - hash + str.charCodeAt(i);
    hash |= 0;
  }
  const hex = Math.abs(hash).toString(16).toUpperCase().padStart(8, "0");
  return `SEC-${hex}-EA`;
}

function EngravedFan({ className }: { className: string }) {
  return (
    <svg
      aria-hidden="true"
      className={className}
      viewBox="0 0 300 200"
      fill="none"
      stroke="currentColor"
      strokeWidth="0.65"
    >
      {Array.from({ length: 16 }, (_, index) => (
        <ellipse
          key={index}
          cx="82"
          cy="83"
          rx={67 + index * 4.6}
          ry={20 + index * 3.8}
          transform={`rotate(${index * 7 - 38} 82 83)`}
        />
      ))}
    </svg>
  );
}

export const CertificateSheet = forwardRef<HTMLDivElement, CertificateSheetProps>(
  function CertificateSheet(
    {
      studentName,
      courseTitle,
      instructorName,
      certificateNumber,
      issuedAt,
      qrCodeDataUrl,
      verificationUrl,
    },
    ref,
  ) {
    const formattedDate = formatDate(issuedAt);
    const secHash = computeShortHash(certificateNumber, studentName, courseTitle, formattedDate);

    return (
      <article ref={ref} className={`certificate-print-sheet ${styles.sheet}`}>
        <div aria-hidden="true" className={styles.frame}>
          <i />
          <i />
          <i />
          <i />
        </div>
        <EngravedFan className={`${styles.engraving} ${styles.engravingTop}`} />
        <EngravedFan className={`${styles.engraving} ${styles.engravingBottom}`} />
        {/* The PDF shares this embossed derivative of the portal’s EduAlto brand mark. */}
        <img
          src="/images/certificate-watermark.png"
          alt=""
          aria-hidden="true"
          className={styles.watermark}
        />

        <header className={styles.header}>
          {/* A native image keeps the logo embedded in the existing PNG export. */}
          <img src="/images/logo-with-text.png" alt="EduAlto Logo" className={styles.logo} />
          <p className={styles.eyebrow}>Nền tảng học tập trực tuyến • Chứng chỉ điện tử</p>
          <h1 className={styles.title}>Chứng nhận hoàn thành</h1>
          <p className={styles.subtitle} lang="en">
            Certificate of Completion
          </p>
        </header>

        <div className={styles.body}>
          <p className={styles.intro}>Chứng nhận rằng học viên</p>
          <p className={styles.recipient}>{studentName}</p>
          <div className={styles.rule} aria-hidden="true">
            <span />
          </div>
          <p className={styles.intro}>
            đã hoàn thành xuất sắc toàn bộ nội dung xuất bản của khóa học
          </p>
          <h2 className={styles.course}>{courseTitle}</h2>
          <p className={styles.intro}>
            Giảng viên hướng dẫn: <strong>{instructorName}</strong>
          </p>
        </div>

        <footer className={styles.footer}>
          <dl className={styles.metadata}>
            <div>
              <dt>Ngày cấp chứng nhận</dt>
              <dd>{formattedDate}</dd>
            </div>
            <div>
              <dt>Mã chứng nhận</dt>
              <dd className={styles.code}>{certificateNumber}</dd>
            </div>
            <div>
              <dt>Mã băm bảo mật (SEC-HASH)</dt>
              <dd className={styles.hash}>{secHash}</dd>
            </div>
          </dl>

          <div className={styles.signatures}>
            <div className={styles.signature}>
              <svg
                aria-hidden="true"
                viewBox="0 0 160 48"
                fill="none"
                stroke="currentColor"
                strokeWidth="2.2"
                strokeLinecap="round"
                strokeLinejoin="round"
              >
                <path d="M 12 36 Q 30 10, 48 24 T 80 18 Q 110 32, 130 14 T 150 28" />
                <path d="M 28 32 C 40 42, 60 44, 90 38" />
              </svg>
              <p>Giảng viên phụ trách</p>
              <span>{instructorName}</span>
            </div>
            <div className={styles.signature}>
              <svg
                aria-hidden="true"
                viewBox="0 0 160 48"
                fill="none"
                stroke="currentColor"
                strokeWidth="2.2"
                strokeLinecap="round"
                strokeLinejoin="round"
              >
                <path d="M 16 30 Q 35 12, 55 26 T 95 16 Q 125 30, 145 16" />
                <circle cx="85" cy="22" r="6" strokeWidth="1.5" />
              </svg>
              <p>Hội đồng Đào tạo EduAlto</p>
              <span lang="en">EduAlto Academic Board</span>
            </div>
          </div>

          <div className={styles.verify}>
            <div className={styles.seal}>
              <strong>TEM BẢO MẬT</strong>
              <span>CHỐNG LÀM GIẢ</span>
              <span className={styles.stars} aria-hidden="true">
                {"★".repeat(5)}
              </span>
              <small lang="en">EDUALTO VERIFIED</small>
            </div>
            {qrCodeDataUrl ? (
              <div className={styles.qr}>
                <img src={qrCodeDataUrl} alt="Mã QR xác thực chứng chỉ" />
                {verificationUrl ? (
                  <a
                    href={verificationUrl}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="focus-ring rounded-sm"
                  >
                    Quét xác thực
                  </a>
                ) : (
                  <span>Quét xác thực</span>
                )}
              </div>
            ) : null}
          </div>
        </footer>
      </article>
    );
  },
);
