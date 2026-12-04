# UniTrust: API na inaasahan ng mga bagong page

Lahat ay JSON. Session cookie ang login. Kapag may error: {"error": "mensahe"} na may status 4xx/5xx.
Ang pera ay string na may 2 decimal, hal. "15000.00". Status: SUBMITTED, RETURNED, SUSPENDED, VERIFIED, APPROVED, REJECTED.

| Endpoint | Role | Request | Response |
|---|---|---|---|
| GET /api/auth/me | lahat ng naka-login | - | {role: DEPARTMENT, AUDITOR, o ADMIN}; 401 kung walang session |
| POST /api/auth/logout | naka-login | {} | {} |
| GET /api/budgets/mine | DEPARTMENT | - | {department, balances: [{category, allocated, disbursed, available}]} |
| GET /api/requests | tatlong staff role | - | {requests: [Request]} |
| POST /api/requests | DEPARTMENT | form fields | {referenceNo} |
| POST /api/requests/resubmit | DEPARTMENT | referenceNo, revisionNo, form fields | {referenceNo} |
| POST /api/requests/audit | AUDITOR | referenceNo, revisionNo, action (VERIFY, RETURN, SUSPEND, REJECT), remarks, documentsChecked, inspectionResult | {} |
| POST /api/requests/decision | ADMIN | referenceNo, revisionNo, action (APPROVE, REJECT), remarks | {blockNo, entryHash} kapag approve; {} kapag reject |

Form fields: projectTitle, recipient, category, amount, supplier, quotationRef, projectScope, targetOutput, notes

Request: referenceNo, department, status, revisionNo, availableBalance, form fields,
history: [{actorRole, action, remarks}]

## Iba pang pagbabago
- GET /api/ledger: {chainVerified: true o false, entries: [...]}. Tinatanggap pa ang lumang array, pero "NOT VERIFIED" ang lalabas.
  Ang entryType ng gastos ay dapat "DISBURSEMENT" para mabilang sa total.
- GET /api/requests/track: idagdag ang blockNo kapag APPROVED, at history. Ang action ng pag-reject ay "REJECT".
  Public ito, kaya status at remarks na puwedeng makita ng publiko lang ang ibalik.

## Mga dapat i-enforce ng Java (hindi sapat ang check sa HTML)
1. Role at department mula sa session, hindi mula sa request body.
2. GET /api/requests: sariling department lang ang makikita ng DEPARTMENT.
3. Tamang status lang ang puwedeng galawin: resubmit = RETURNED, audit = SUBMITTED, decision = VERIFIED.
4. Kung luma ang revisionNo o nagbago na ang status, mag-return ng 409.
5. VERIFY: kailangan ang documentsChecked at inspectionResult. Ibang action: kailangan ang remarks (sa admin, REJECT lang).
   I-save ang mga ito sa history.
6. Amount: mas mataas sa 0 at hindi lampas sa available. I-check ulit sa approval.
7. Approval, history, at block: iisang database transaction na may row lock sa allocation.
8. Idagdag sa ALLOWED_HTML_FILES ang request.html, auditor.html, approval.html.
