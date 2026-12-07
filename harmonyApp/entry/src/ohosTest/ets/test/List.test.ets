import loginEncryptionTest from './LoginEncryption.test';
import ohosServicesTest from './OhosServices.test';
import weekCardTest from './WeekCard.test';

export default function testsuite(): void {
  loginEncryptionTest();
  ohosServicesTest();
  weekCardTest();
}
