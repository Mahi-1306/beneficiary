# Coordinator Intake & Validation Guide (Pilot 50)

Place completed annotator workbooks here upon collection:
- `Pilot_Annotator_A.xlsx`
- `Pilot_Annotator_B.xlsx`

Run the pilot submission validator from the repository root:

```powershell
python remediation/v2/validate_pilot_submissions.py --a remediation/v2/human_annotation/coordinator/Pilot_Annotator_A.xlsx --b remediation/v2/human_annotation/coordinator/Pilot_Annotator_B.xlsx --export-dir remediation/v2/human_annotation/coordinator/validated
```

Remember:
- Keep `annotator_A/` and `annotator_B/` strictly isolated.
- Never place provenance files, expected jurisdiction tables, or the other annotator's file inside `annotator_A/` or `annotator_B/`.
- Do not compute inter-annotator agreement scores until two genuine completed human submissions exist.
