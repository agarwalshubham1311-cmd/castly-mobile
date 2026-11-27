import { SupportDetail } from '@/components/MarketplaceOperations';
export default async function Page({ params }: { params: Promise<{ id: string }> }) {
  return <SupportDetail investigation id={(await params).id} />;
}
