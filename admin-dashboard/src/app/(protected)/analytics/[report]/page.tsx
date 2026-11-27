import { AnalyticsDashboard } from '@/components/Analytics';
import { notFound } from 'next/navigation';
export default async function Page({ params }: { params: Promise<{ report: string }> }) {
  const { report } = await params;
  if (
    ![
      'marketplace',
      'finance',
      'executive',
      'growth',
      'engagement',
      'trust',
      'operations',
    ].includes(report)
  )
    notFound();
  return (
    <AnalyticsDashboard
      report={
        report as
          'marketplace' | 'finance' | 'executive' | 'growth' | 'engagement' | 'trust' | 'operations'
      }
    />
  );
}
