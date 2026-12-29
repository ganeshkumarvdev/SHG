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

<!--
### Dashboard
![SHG Dashboard](screenshots/dashboard.png)

### SHG & Member Management
![SHG Management](screenshots/shg-management.png)

### Bank Loan & Repayment Tracking
![Loan Management](screenshots/loan-management.png)

### Payment Approval Workflow
![Payment Approval](screenshots/payment-approval.png)

### Reports
![Financial Reports](screenshots/reports.png)
-->

