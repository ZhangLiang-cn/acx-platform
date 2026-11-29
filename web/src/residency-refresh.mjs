/** Only poll visible, idle, explicitly opted-in monitoring panels. */
export function canPollResidency({enabled,visible,busy,working,confirming}){
 return enabled===true&&visible===true&&!busy&&!working&&!confirming
}
