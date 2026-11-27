import { OperationsDirectory } from '@/components/MarketplaceOperations';
import { directories, type Kind } from '@/lib/operations';
import { notFound } from 'next/navigation';
export default async function Page({ params }: { params: Promise<{ kind: string }> }) {
  const { kind } = await params;
  if (!Object.hasOwn(directories, kind)) notFound();
  return <OperationsDirectory kind={kind as Kind} />;
}
