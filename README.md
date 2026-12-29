# SHG Management & Bank Loan Monitoring System

A full-stack web application designed to help organizations manage Self-Help Groups (SHGs), their members, bank loans, repayment schedules and financial approvals from a single platform.

## About the Project

Managing SHG records, tracking loan installments and verifying repayments manually can be time-consuming and difficult to monitor. This project aims to simplify these operations through a centralized, role-based application that provides better visibility into group activities, outstanding payments and financial records.

The system supports both Tamil and English and is designed for administrators, SHG leaders and field staff.

## Key Features

- **SHG & Member Management:** Register groups, maintain member records and assign leaders and field staff.
- **Bank Loan Management:** Manage loan details, installment schedules, outstanding balances and loan closure.
- **Repayment Tracking:** Record installments and monitor upcoming, partial and overdue payments.
- **Approval Workflows:** Separate repayment submission, verification and approval to improve financial control.
- **Role-Based Access Control (RBAC):** Configure permissions and restrict access to assigned groups and geographical areas.
- **Dashboards & Reports:** Monitor loan status, repayment progress, financial summaries and follow-up activities.
- **Audit Logging:** Maintain a traceable history of important administrative and financial actions.
- **Multilingual Support:** Provide Tamil and English interfaces.

## Technology Stack

| Layer | Technology |
| --- | --- |
| Backend | Java 17, Spring Boot, Spring Security |
| Frontend | Angular 21, TypeScript |
| Database | PostgreSQL |
| Persistence | Spring Data JPA, Hibernate |
| Database migrations | Flyway |
| API | REST APIs |
| Deployment | Docker, Docker Compose, Nginx |
| CI/CD | GitHub Actions |

## System Architecture

The application is designed as a modular monolith to keep development and deployment simple while allowing individual business modules to evolve independently.

```mermaid
flowchart TD
    A["Angular 21 Web Application"] --> B["Spring Boot REST APIs"]
    B --> C["Spring Security / RBAC"]
    C --> D["SHG and Member Management"]
    C --> E["Loan and Repayment Management"]
    C --> F["Approvals, Reports and Notifications"]
    D --> G["Spring Data JPA / Hibernate"]
    E --> G
    F --> G
    G --> H[("PostgreSQL")]
    I["Flyway Migrations"] --> H
```

The planned financial controls include database transactions, idempotency checks, group-level data isolation and audit trails to help prevent duplicate payments and maintain consistent financial records.

## Project Status

In active development. The features above describe the intended system scope; implementation and testing are progressing in phases.

## Screenshots

<!-- Add your application screenshots below. Store images in a screenshots/ folder in the repository root, then uncomment or update the relevant Markdown lines. -->
<img width="1919" height="960" alt="Screenshot 2026-12-29 092539" src="https://github.com/user-attachments/assets/7b268c54-d908-4227-bb3d-6ef708de2935" />


<!--
### Dashboard
![SHG Dashboard](screenshots/dashboard.png)
<img width="1919" height="950" alt="Screenshot 2026-12-29 092557" src="https://github.com/user-attachments/assets/4ca9159d-8627-4a84-940c-4127faaffc1a" />


### SHG & Member Management
![SHG Management](screenshots/shg-management.png)
<img width="1919" height="958" alt="Screenshot 2026-12-29 092605" src="https://github.com/user-attachments/assets/4d019e22-339b-4b4a-a48e-9efa6d07489c" />


### Bank Loan & Repayment Tracking
![Loan Management](screenshots/loan-management.png)
<img width="1919" height="954" alt="Screenshot 2026-12-29 092623" src="https://github.com/user-attachments/assets/6bf6e5bf-5ebc-418c-a7bf-6bde2ac85037" />


### Payment Approval Workflow
![Payment Approval](screenshots/payment-approval.png)
<img width="1919" height="955" alt="Screenshot 2026-12-29 092656" src="https://github.com/user-attachments/assets/fe316d4e-a549-409a-94de-386f33ac3e27" />
<img width="1919" height="957" alt="Screenshot 2026-12-29 092642" src="https://github.com/user-attachments/assets/6d020f08-943b-4018-90ee-7dfa00b2eae1" />
<img width="1919" height="955" alt="Screenshot 2026-12-29 092636" src="https://github.com/user-attachments/assets/696bb53a-9142-4e16-adc5-ae044983084d" />
<img width="1919" height="956" alt="Screenshot 2026-12-29 092630" src="https://github.com/user-attachments/assets/011d6e87-b4f5-4d18-a69b-09485d49e149" />


### Reports
![Financial Reports](screenshots/reports.png)
-->

