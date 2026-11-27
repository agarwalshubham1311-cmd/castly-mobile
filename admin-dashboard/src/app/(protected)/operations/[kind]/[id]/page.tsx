import { OperationDetail } from '@/components/MarketplaceOperations';
import { directories, type Kind } from '@/lib/operations';
import { notFound } from 'next/navigation';
export default async function Page({ params }: { params: Promise<{ kind: string; id: string }> }) {
  const { kind, id } = await params;
  if (!Object.hasOwn(directories, kind) || !/^[0-9a-f-]{36}$/.test(id)) notFound();
  return <OperationDetail kind={kind as Kind} id={id} />;
}
