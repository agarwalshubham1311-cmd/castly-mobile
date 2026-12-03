import { DedicatedReportViewer } from '@/components/ReportTemplates';
export default async function Page({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return <DedicatedReportViewer id={id} />;
}
