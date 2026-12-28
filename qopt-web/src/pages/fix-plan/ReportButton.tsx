import { useState } from 'react';
import { useProblems } from '@/entities/problem';
import { useSuggestions } from '@/entities/suggestion';
import { useVerifications } from '@/entities/verification';
import { Button, Dialog, SegmentedControl } from '@/shared/ui';
import { buildReport, periodLabels, reportCsv, type ReportPeriod } from './report/report';
import styles from './FixPlanPage.module.css';

const periods = (['24h', '7d', '30d'] as const).map((value) => ({ value, label: periodLabels[value] }));

/** PROTOTYPE: the project report is a file, not a page. The PDF would come from the platform. */
export function ReportButton({ projectId }: { projectId: number }) {
  const [open, setOpen] = useState(false);
  const [period, setPeriod] = useState<ReportPeriod>('7d');
  const [format, setFormat] = useState<'pdf' | 'csv'>('pdf');
  const problems = useProblems(projectId, period).data?.items;
  const suggestions = useSuggestions(projectId).data;
  const tests = useVerifications(projectId).data;
  const ready = problems && suggestions && tests;
  const save = () => {
    if (!ready) return;
    const csv = reportCsv(buildReport(period, new Date(), problems, suggestions, tests));
    const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
    const a = document.createElement('a');
    a.href = url;
    a.download = `qopt-report-project-${projectId}-${period}.csv`;
    a.click();
    URL.revokeObjectURL(url);
    setOpen(false);
  };
  return (
    <>
      <Button onClick={() => setOpen(true)}>Download report</Button>
      <Dialog
        open={open}
        title="Download report"
        onClose={() => setOpen(false)}
        footer={
          <>
            <Button onClick={() => setOpen(false)}>Cancel</Button>
            <Button variant="primary" disabled={!ready} onClick={save}>
              Download
            </Button>
          </>
        }
      >
        <div className={styles.report}>
          <SegmentedControl
            legend="Period"
            name="report-period"
            value={period}
            options={periods}
            onChange={setPeriod}
          />
          <SegmentedControl
            legend="File"
            name="report-format"
            value={format}
            options={[
              { value: 'pdf', label: 'PDF' },
              { value: 'csv', label: 'CSV' },
            ]}
            onChange={setFormat}
          />
        </div>
      </Dialog>
    </>
  );
}
