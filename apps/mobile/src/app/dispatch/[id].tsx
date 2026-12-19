import { useLocalSearchParams } from 'expo-router';
import { CompanyWorkDetailScreen } from '../../features/dispatch';

export default function CompanyWorkRoute() {
  const { id } = useLocalSearchParams<{ id: string }>();
  return <CompanyWorkDetailScreen key={id} id={id} />;
}
