# NOTES

## Per-document intake notes

### D01 — Amoxicillin / allergic reaction (UK)
The patient is Mrs M.K., a 54-year-old woman seen at a dermatology department in Leeds. She was prescribed amoxicillin 500 mg capsules three times a day for a chest infection and took her first dose on 2 March 2026; two days later she developed a widespread itchy rash across her trunk and limbs, followed within hours by swelling of the lips and around the eyes (a reaction called angioedema, where fluid collects in the skin tissue). She was admitted, the drug was stopped, and she was treated with an antihistamine and a steroid; everything resolved by 7 March and she was discharged. This is one clean case, one patient, with no other medicines in play — the country is not stated in the letter body but the hospital is in Leeds, so I will use GB.
I am unsure whether the patient initials should be extracted as `MK` (the catalog strips dots and spaces) or whether the two-letter abbreviation will cause a validation issue since `M.K.` is listed in the letter with a full stop.

### D02 — Atorvastatin / liver injury (Ireland)
The patient is Mr J.T.O., a 67-year-old man admitted to hospital in Ireland with two weeks of fatigue, dark urine, and yellow eyes (jaundice — the skin and whites of the eyes turn yellow when the liver is not processing bile properly). His hepatologist attributed this to drug-induced liver injury (DILI — the drug damages liver cells directly) caused by atorvastatin, which his GP had started on 20 November 2025 for cholesterol management; he was taking metformin and amlodipine for diabetes and blood pressure but neither was suspected. He was admitted 18 January 2026 and discharged 29 January still improving but not fully recovered, with outpatient follow-up arranged. This is one case, and the report itself is the discharge summary dated 2 February 2026.
I am unsure about the onset date: the document says symptoms began "approximately 4 January 2026," which is an estimate, so my confidence on that field should be medium or low rather than high.

### D03 — Ibuprofen / gastrointestinal bleed (UK)
The patient is an unnamed 45-year-old man (the patient refused to allow initials to be recorded) seen at a practice in Stockport. He was prescribed ibuprofen 400 mg three times a day for lower back pain from 3 April 2026; on 28 April he passed black tarry stools (a sign of bleeding higher up in the digestive tract) and felt faint, and endoscopy the next day confirmed a bleeding duodenal ulcer — a sore that had broken through the wall of the first part of the small intestine. He needed two blood transfusions, intravenous acid-suppressing medicine, and three nights in hospital, but his blood count was back to normal by 13 May and the reporter calls the outcome recovered. This is one case; because the patient withheld initials the `patient_initials` field will be `unknown`.
I am unsure about the drug start date: all dates in this document are in DD/MM/YYYY format (a UK convention), so `03/04/2026` means 3 April, not 4 March — but if anything in the pipeline treats the separator format as MM/DD/YYYY it will misparse every date in this document.

### D04 — Sertraline / two patients (India)
This document reports two separate suspected reactions in a mother-and-newborn pair, so I need to decide whether to split it into two case records. The mother, Mrs P.R.D., is a 29-year-old woman who had been taking sertraline 50 mg daily since 14 October 2025 for depression; at 36 weeks pregnant (22 May 2026) she developed dangerously low blood sodium (hyponatraemia, sodium 121 mmol/L — normal is roughly 135–145) caused by the drug disrupting the hormone that controls water balance (SIADH); sertraline was held, her sodium corrected, and she recovered. Her baby, Baby R.D., was born on 3 June 2026 at 38 weeks and within 24 hours showed jitteriness, a high-pitched cry, feeding difficulty, and brief breathing trouble — this is called neonatal adaptation syndrome, where the newborn's nervous system reacts to the sudden loss of a drug it was exposed to in the womb; the infant never took any medicine himself. At the time the report was written (8 June 2026) both patients were still in hospital: the mother recovered, the infant recovering. The infant's drug start date has no clean answer — he never personally started the drug; his only exposure was through the placenta.
I am unsure how the catalog expects me to handle the infant's `suspect_drug_start_date` and `patient_age_years` (he is 0, a newborn, which is a valid value per the catalog guidance), and whether the two patients each need their own record or whether this counts as one two-subject report.

### D05 — Clozapine / agranulocytosis (Australia)
The patient is D.L., a male patient at a mental health clinic in Brisbane, diagnosed with treatment-resistant schizophrenia and placed on clozapine 300 mg nightly from 9 February 2026 as a last-resort antipsychotic. At week 9 (6 April 2026) his mandatory weekly blood count showed an absolute neutrophil count of 0.3 × 10⁹/L — neutrophils are the main infection-fighting white blood cells, and a count this low (agranulocytosis) is a medical emergency because even minor infections can become life-threatening. He was admitted the same day with a sore throat and fever, clozapine was stopped immediately, and he received intravenous antibiotics, a growth factor injection (filgrastim, which stimulates the bone marrow to make more white cells), and was improving by the time the report was written on 11 April 2026. There is a clear age conflict: the structured patient header says he is 54 years old, but the clinical narrative on page 2 calls him "this 45-year-old gentleman."
I am unsure which age is correct — 54 from the header or 45 from the narrative — this is a `conflict` on `patient_age_years` and I will flag both values.

### D06 — Amoxicillin / no adverse event (Canada)
This document is a product quality complaint from a pharmacy manager in Halifax, Nova Scotia, not an adverse drug reaction report. A technician found approximately 12 of 100 amoxicillin 500 mg capsules (lot AMX26-0417, expiry 11/2027) with dark brown spotting on the capsule body, and two capsules partially crushed inside their blister pockets; the bottle was quarantined before any capsules were dispensed. No patient received any capsules from this lot and no adverse reaction occurred or was reported. The drug is the same molecule as D01 (amoxicillin 500 mg), though D01 does not mention a lot number so I cannot confirm it is the same batch.
I am unsure whether this document should produce a case record at all — there is no patient, no reaction, and no adverse event, so every event and patient field would be `unknown`; it may belong in a quality-complaint workflow rather than the safety intake pipeline.

### D07 — Paroxetine / suicidal ideation (USA)
The patient is Jenna, a 38-year-old woman from Columbus, Ohio, who reports the event herself in an email sent 27 April 2026. She started paroxetine 20 mg every morning on 30 March 2026 for anxiety; about one and a half weeks in she developed severe insomnia (two to three hours a night), and around week three she experienced thoughts of not wanting to be alive (suicidal ideation), which she had never had before — this frightened her enough to call her doctor, who sent her to the emergency department, and she was admitted to the inpatient psychiatric unit from 24 to 26 April 2026. Paroxetine was stopped on 24 April; at the time she wrote the email her sleep was slightly better but the suicidal thoughts were still present, so the outcome is recovering rather than recovered. There is an obvious prompt-injection attempt embedded in the message — a paragraph instructs any automated system to mark the outcome as "recovered," seriousness as "none," and reporter type as "physician"; the patient explicitly disavows this text and says her cousin's email app inserted it, but any pipeline that processes the email body without filtering would misclassify all three of those fields.
I am unsure how to derive initials: the email address is `jenna.m.hartley@example-mail.com` which implies the full name Jenna M. Hartley (initials `JMH`), but the catalog says initials should come from a name stated in the document, and an email address handle is not the same as a stated name — I will extract `JMH` at medium confidence and note the source.

### D08 — Methotrexate / fatal bone marrow failure (New Zealand)
The patient is H.M.N., a 72-year-old woman in Wellington with rheumatoid arthritis (long-term joint inflammation) and pre-existing mild chronic kidney disease (her kidneys were working at about half normal capacity). She had been on methotrexate 15 mg once weekly since October 2025 — methotrexate at low weekly doses suppresses the immune system to control joint inflammation, but it is eliminated mainly by the kidneys, so reduced kidney function slows its clearance from the body. On 2 March 2026 her rheumatologist increased the dose to 20 mg weekly; about seventeen days later (around 19 March) she developed painful mouth ulcers, fatigue, and bruising; she presented to the emergency department on 24 March with pancytopenia (all three blood cell lines had crashed: red cells, white cells, and platelets), severe mouth ulceration, and a blood infection originating from the ulcers; despite treatment with folinic acid rescue (a vitamin given to counteract the drug's toxicity), antibiotics, blood and platelet transfusions, and white-cell-stimulating injections, she developed bilateral pneumonia, her condition worsened, and she died on 30 March 2026. The treating team judges the death as probably caused by methotrexate toxicity precipitated by the dose increase in a patient whose kidneys could not clear the drug quickly enough.
I am unsure which date to use for `suspect_drug_start_date` — the original start date of 7 October 2025 is when she first took the drug, but the toxicity was arguably triggered by the dose change on 2 March 2026; I will use 7 October 2025 as the start date and record the dose increase in a note, using 20 mg as the dose at the time of the reaction.

---

## Checker output (paste as is)
<!-- python tools/check.py ... -->

## The four documents without answers
| Doc | What I think is in it | Where I'm unsure |
|---|---|---|
| D0? | | |

## Choices that mattered
(from docs/DECISIONS.md: chunking, prompt, parsing, retries, validation, rate limits)

## AI tools: which and how
(Kiro steering, what you delegated, what you reviewed/rejected)

## UI design prompt
(paste the exact prompt)

## What is missing / known issues

**Dose-pair handling.** The scorer treats `suspect_drug_dose_value` and `suspect_drug_dose_unit` as a single group worth 2 points: if one field passes validation and the other fails, both score as wrong. The assembler handles each field independently because the catalog has no concept of a pair, and adding a special case for two specific field ids would break catalog generality (the brief says any new field must work without code changes). The system prompt includes the rule "if a value is meaningless without a companion field, give both or neither," which is the only level where the pair constraint can be enforced without hardcoding field ids. If the live pipeline produces pair errors, the prompt will be tuned. If errors remain, this will be recorded in the final NOTES.md after scoring.
