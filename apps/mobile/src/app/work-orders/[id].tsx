import { useLocalSearchParams } from 'expo-router';
import { WorkOrderDetailScreen } from '../../features/work-orders/WorkOrderDetailScreen';

export default function WorkOrderRoute() {
  const { id } = useLocalSearchParams<{ id: string }>();
  return <WorkOrderDetailScreen key={id} id={id} />;
}
