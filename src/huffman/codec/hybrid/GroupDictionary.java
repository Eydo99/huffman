package huffman.codec.hybrid;

import huffman.model.ByteGroup;

import java.util.*;

//The dictionary turns the input into literals and matches
public class GroupDictionary {

    private static final int WINDOW_BYTES = 32 * 1024;
    private static final int MIN_MATCH_BYTES = 4;
    private static final int MAX_MATCH_GROUPS = 255;
    private static final int MAX_CANDIDATES = 64;

    //building unit
    interface Token{}

    //carry the original group bytes
    record Literal(ByteGroup group) implements  Token{}

    //how many groups to copy from earlier in the output and how far back to start.
    record Match(int distance,int length) implements Token{}

    //decode tokens into the original byte groups input
    static List<ByteGroup> decodeTokens(List<Token> tokens)
    {
        //Create an empty list that will store decoded tokens
        ArrayList<ByteGroup> byteGroups=new ArrayList<>();

        //loop over the tokens list
        for(Token token:tokens)
        {
            //token is literal.append its group directly
            if(token instanceof Literal(ByteGroup group))
                byteGroups.add(group);

            //token is a match
            if(token instanceof Match(int distance, int length)){

                if (distance < 1 || distance > byteGroups.size() || length < 1 || length > distance) {
                    throw new IllegalArgumentException("Invalid dictionary match");
                }

                //calculate the start of the copying
                int start=byteGroups.size()- distance;

                //copy the groups according to the length
                for(int i = 0; i< length; i++)
                    byteGroups.add(byteGroups.get(start+i));
            }
        }

        //return the decoded byte groups
        return byteGroups;
    }

    //encode the byte groups into list of literals and matches (tokens)
    static List<Token> encodeTokens(List<ByteGroup> groups,int n)
    {
        if(n<=0)
            throw new IllegalArgumentException("group size must be positive");

        //how many groups you’re allowed to look back.
        int windowSize=WINDOW_BYTES/n;

        //the shortest match the encoder will accept
        //How many whole groups do I need to cover at least four bytes?
        int minimumGroups=1+(MIN_MATCH_BYTES-1)/n;


        //table to cache the hashes for small group sizes
        int[] prefixHashes = null;

        //caching works only with small hashes
        if (n == 1 || n == 2) {

            //every position gets its own slot
            prefixHashes = new int[groups.size()];

            //loop only visits positions with at least minimumGroups groups left
            for (int i = 0;i<=groups.size()-minimumGroups;i++) {
                prefixHashes[i]=prefixHash(groups,i,minimumGroups);
            }
        }

        //output list to store the encoded tokens
        List<Token> encodedTokens=new ArrayList<>();

        //map to store the positions keyed by their prefix hash
        HashMap<Integer,ArrayDeque<Integer>> positionsByHash=new HashMap<>();

        //start from the beginning of the list
        int position=0;

        //loop until reaching the end of byte group list
        while(position<groups.size())
        {
            //get the match for the current position
            Match match = findBestMatch(groups, positionsByHash, position, windowSize, minimumGroups,prefixHashes);

            //store the start position to add all positions starting from it up to the offset of best length
            int startPosition = position;

            //there are min groups or more consecutive matching groups
            if(match!=null)
            {
                //add a match object with distance back the offset between the current position and best candidate and
                //copy exactly best length groups starting from best candidate
                encodedTokens.add(match);

                //advance by that best length since the next best length positions will be calculated from the match token
                position+=match.length();
            }
            //there are no consecutive matching groups
            else
            {
                //add that group as a literal with its byte group
                encodedTokens.add(new Literal(groups.get(position)));

                //move to the next byte group
                position++;
            }

            //add every position just encoded to the lookup
            //remove every position outside the window from the map
            for (int i = startPosition; i < position; i++) {
                rememberPosition(positionsByHash, groups, i, minimumGroups,prefixHashes);
                forgetPosition(positionsByHash, groups, i - windowSize, minimumGroups,prefixHashes);

            }
        }

        //return the tokens after encoding
        return encodedTokens;
    }

    //helper method that find the best candidate and the length to copy and wraps it in a match record
    private static Match findBestMatch(List<ByteGroup> groups, Map<Integer, ArrayDeque<Integer>> positionsByHash,
                                       int position, int windowSize, int minimumGroups,int[] prefixHashes)
    {
        //at least minimum groups should remain to have a match otherwise it will be literal
        if(groups.size()-position<minimumGroups)
            return null;

        //get the hash for the current prefix
        int prefixHash=prefixHashes==null?prefixHash(groups,position,minimumGroups):prefixHashes[position];

        //get the dequeue of earlier positions for that hash
        ArrayDeque<Integer> candidates=positionsByHash.get(prefixHash);

        //if that hash hasn't a dequeue then this hash occurs for the firs time so it has no candidates to match with
        if(candidates==null)
            return null;

        //the first candidate
        int earliestCandidate = Math.max(0, position - windowSize);

        //store the largest number of consecutive matching groups
        int bestLength=0;

        //store the candidate from where the streak started
        int bestCandidate=0;

        //counter to know how many candidates we have tried
        int count=0;

        //loop over candidates from newest to oldest
        for(int candidate: candidates)
        {
            //Stop when a candidate is older than earliestCandidate or checked max candidates.
            if(candidate<earliestCandidate||count>=MAX_CANDIDATES)
                break;

            //get the length of  consecutive matching groups using the current candidate and position
            int currentLength=matchLength(groups,candidate,position);

            count++;

            //update the best length and best candidate if the current candidate is better
            //search nearest first,equal-length matches keep the closer candidate.
            if(currentLength>bestLength)
            {
                bestLength=currentLength;
                bestCandidate=candidate;
            }
        }

        //the best length is less than required groups to form at least 4 bytes
        if(bestLength<minimumGroups)
            return null;

        return new Match(position-bestCandidate,bestLength);
    }

    //How many groups match at these two positions?
    //position is where you are in the input.candidate is an earlier index you want to copy from.
    private static int matchLength(List<ByteGroup> groups, int candidate, int position)
    {
        //how many consecutive groups have matched so far.
        int length=0;

        //continue while the next input group exists and the source haven't reached the start of the match,and match length is still<255;
        while((position+length<groups.size()) && (length<position-candidate) & length<MAX_MATCH_GROUPS)
        {
            //get the group at the candidate index
            ByteGroup candidateGroup=groups.get(candidate+length);

            //get the group at the position index
            ByteGroup positionGroup=groups.get(position+length);

            //compare the groups
            if(!candidateGroup.equals(positionGroup))

                //they don't match so the streak ended
                break;

            //they match so increase teh no of consecutive groups that have matched
            length++;

        }

        //return the number of consecutive matching groups
        return length;
    }

    //method that record earlier positions by their prefix hash.
    private static void rememberPosition(Map<Integer, ArrayDeque<Integer>> positionsByHash, List<ByteGroup> groups, int position, int minimumGroups,int[] prefixHashes)
    {
        //There aren’t enough groups left to form a prefix.
        if(groups.size()-position<minimumGroups)
            return;

        //compute the hash for that prefix
        int hash=prefixHashes==null?prefixHash(groups,position,minimumGroups):prefixHashes[position];

        //add the position to the front of its deque.computeIfAbsent creates the deque the first time a hash appears:
        positionsByHash.computeIfAbsent(hash, key -> new ArrayDeque<>()).addFirst(position);
    }

    //method that remove old positions from the hash map as the window moves
    private static void forgetPosition(Map<Integer, ArrayDeque<Integer>> positionsByHash, List<ByteGroup> groups, int position, int minimumGroups,int[] prefixHashes)
    {
        //There aren’t enough groups left to form a prefix or position is -ve.
        if(position<0||groups.size()-position<minimumGroups)
            return;

        //compute the hash for that prefix
        int hash=prefixHashes==null?prefixHash(groups,position,minimumGroups):prefixHashes[position];

        //get the dequeue of earlier positions for that hash
        ArrayDeque<Integer> candidates=positionsByHash.get(hash);

        if (candidates != null && !candidates.isEmpty() && candidates.peekLast() == position) {

            //Remove the expired position from the back of the deque
            candidates.removeLast();

            //If the deque becomes empty, remove its key from the map.
            if (candidates.isEmpty()) {
                positionsByHash.remove(hash);
            }
        }
    }

    //calculate a hash from the first minimumGroups groups starting at position
    private static int prefixHash(List<ByteGroup> groups, int position, int minimumGroups)
    {

        //variable to store the hash
        int hash =0;

        //loop over groups starting from index position up to the next minGroups positions
        for(int i=position;i<position+minimumGroups;i++)
        {

            //get the bytes stored in the byte group
            byte[] currentBytes=groups.get(i).getBytes();

            //loop over each byte
            for(byte currentByte: currentBytes)

                //currentByte & 0xFF treats the byte as a number from 0 to 255
                //hash*257 changes the contribution of the bytes you’ve already read.That helps the hash depend on byte order.
                //^ combines the two values bit by bit.
                hash=(hash*257) ^ (currentByte&0xFF);
        }

        //return the calculated hash for that position
        return hash;
    }

}
