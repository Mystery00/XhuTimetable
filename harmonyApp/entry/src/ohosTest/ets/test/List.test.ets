import loginEncryptionTest from './LoginEncryption.test';
import ohosServicesTest from './OhosServices.test';
import weekCardTest from './WeekCard.test';
import widgetCardStateTest from './WidgetCardState.test';
import scoreListStateTest from './ScoreListState.test';

export default function testsuite(): void {
  loginEncryptionTest();
  ohosServicesTest();
  weekCardTest();
  widgetCardStateTest();
  scoreListStateTest();
}
